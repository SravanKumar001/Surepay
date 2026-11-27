package com.surepay.payments.web;

import com.surepay.payments.ConfirmPaymentRequest;
import com.surepay.payments.PaymentService;
import com.surepay.payments.domain.PaymentAttemptRow;
import com.surepay.payments.domain.PaymentRow;
import com.surepay.payments.repo.PaymentFilters;
import com.surepay.shared.context.MerchantContext;
import com.surepay.shared.context.MerchantPrincipal;
import com.surepay.shared.idempotency.IdempotencyOutcome;
import com.surepay.shared.idempotency.IdempotencyService;
import com.surepay.shared.web.ApiException;
import com.surepay.shared.web.ListResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

/** Payment intents, confirmation and cancellation (docs/PRODUCT.md FR-PAY, FR-TXN). */
@RestController
@RequestMapping("/v1/payments")
public class PaymentController {

	private final PaymentService paymentService;
	private final IdempotencyService idempotency;
	private final ObjectMapper json;

	public PaymentController(PaymentService paymentService, IdempotencyService idempotency, ObjectMapper json) {
		this.paymentService = paymentService;
		this.idempotency = idempotency;
		this.json = json;
	}

	@PostMapping
	public ResponseEntity<String> create(@RequestHeader("Idempotency-Key") String idempotencyKey,
			@Valid @RequestBody CreatePaymentRequest body, HttpServletRequest request) {
		MerchantPrincipal principal = MerchantContext.require();
		if (body.currency() != null && !"INR".equals(body.currency())) {
			throw ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error",
					"currency_not_supported", "Only INR is supported", "currency");
		}
		return respond(idempotency.execute(principal.merchantId(), "api", idempotencyKey, request.getMethod(),
				request.getRequestURI(), json.writeValueAsString(body), () -> {
					PaymentRow row = paymentService.create(principal.merchantId(), body.amount(), body.description(),
							body.customerEmail(), toJson(body.metadata()));
					return new IdempotencyOutcome(200, json.writeValueAsString(toResponse(row, null)));
				}));
	}

	@PostMapping("/{id}/confirm")
	public ResponseEntity<String> confirm(@PathVariable String id,
			@RequestHeader("Idempotency-Key") String idempotencyKey, @Valid @RequestBody ConfirmPaymentRequest body,
			HttpServletRequest request) {
		MerchantPrincipal principal = MerchantContext.require();
		return respond(idempotency.execute(principal.merchantId(), "api", idempotencyKey, request.getMethod(),
				request.getRequestURI(), json.writeValueAsString(body), () -> {
					PaymentService.ConfirmedWithAttempt result = confirmByMethod(principal.merchantId(), id, body);
					return new IdempotencyOutcome(200,
							json.writeValueAsString(toResponse(result.payment(), List.of(result.attempt()))));
				}));
	}

	@PostMapping("/{id}/cancel")
	public ResponseEntity<String> cancel(@PathVariable String id,
			@RequestHeader("Idempotency-Key") String idempotencyKey, HttpServletRequest request) {
		MerchantPrincipal principal = MerchantContext.require();
		return respond(idempotency.execute(principal.merchantId(), "api", idempotencyKey, request.getMethod(),
				request.getRequestURI(), "", () -> {
					PaymentRow row = paymentService.cancel(principal.merchantId(), id);
					return new IdempotencyOutcome(200, json.writeValueAsString(toResponse(row, null)));
				}));
	}

	@GetMapping("/{id}")
	public PaymentResponse get(@PathVariable String id) {
		MerchantPrincipal principal = MerchantContext.require();
		PaymentRow row = paymentService.get(principal.merchantId(), id);
		List<PaymentAttemptRow> attempts = paymentService.attemptsFor(principal.merchantId(), id);
		return toResponse(row, attempts);
	}

	@GetMapping
	public ListResponse<PaymentResponse> list(
			@RequestParam(defaultValue = "20") int limit,
			@RequestParam(name = "starting_after", required = false) String startingAfter,
			@RequestParam(required = false) String status,
			@RequestParam(required = false) String method,
			@RequestParam(name = "created_gte", required = false) Instant createdGte,
			@RequestParam(name = "created_lte", required = false) Instant createdLte,
			@RequestParam(name = "amount_gte", required = false) Long amountGte,
			@RequestParam(name = "amount_lte", required = false) Long amountLte,
			@RequestParam(required = false) String q) {
		MerchantPrincipal principal = MerchantContext.require();
		int pageSize = Math.min(Math.max(limit, 1), 100);
		PaymentFilters filters = new PaymentFilters(status, method, createdGte, createdLte, amountGte, amountLte, q);
		List<PaymentRow> rows = paymentService.list(principal.merchantId(), filters, startingAfter, pageSize + 1);
		boolean hasMore = rows.size() > pageSize;
		var page = (hasMore ? rows.subList(0, pageSize) : rows).stream().map(r -> toResponse(r, null)).toList();
		return new ListResponse<>(page, hasMore);
	}

	@GetMapping(value = "/export", produces = "text/csv")
	public ResponseEntity<String> export(
			@RequestParam(required = false) String status,
			@RequestParam(required = false) String method,
			@RequestParam(name = "created_gte", required = false) Instant createdGte,
			@RequestParam(name = "created_lte", required = false) Instant createdLte,
			@RequestParam(name = "amount_gte", required = false) Long amountGte,
			@RequestParam(name = "amount_lte", required = false) Long amountLte,
			@RequestParam(required = false) String q) {
		MerchantPrincipal principal = MerchantContext.require();
		PaymentFilters filters = new PaymentFilters(status, method, createdGte, createdLte, amountGte, amountLte, q);
		List<PaymentRow> rows = paymentService.export(principal.merchantId(), filters);
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType("text/csv"))
				.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"payments.csv\"")
				.body(CsvExport.render(rows));
	}

	private PaymentService.ConfirmedWithAttempt confirmByMethod(String merchantId, String paymentId,
			ConfirmPaymentRequest body) {
		if ("card".equals(body.method())) {
			if (body.card() == null) {
				throw validation("card details are required for method \"card\"", "card");
			}
			var c = body.card();
			return paymentService.confirmCard(merchantId, paymentId, c.number(), c.expMonth(), c.expYear(),
					c.cvc());
		}
		if ("upi".equals(body.method())) {
			if (body.upi() == null) {
				throw validation("upi details are required for method \"upi\"", "upi");
			}
			return paymentService.confirmUpi(merchantId, paymentId, body.upi().vpa());
		}
		throw validation("method must be \"card\" or \"upi\"", "method");
	}

	private ResponseEntity<String> respond(IdempotencyOutcome outcome) {
		HttpHeaders headers = new HttpHeaders();
		if (outcome.replayed()) {
			headers.add("Idempotent-Replayed", "true");
		}
		return ResponseEntity.status(outcome.status()).headers(headers).contentType(MediaType.APPLICATION_JSON)
				.body(outcome.bodyJson());
	}

	private String toJson(Object value) {
		return value == null ? null : json.writeValueAsString(value);
	}

	private PaymentResponse toResponse(PaymentRow row, List<PaymentAttemptRow> attempts) {
		List<PaymentAttemptResponse> attemptResponses = attempts == null ? null
				: attempts.stream().map(this::toAttemptResponse).toList();
		PaymentAttemptResponse latest =
				attemptResponses == null || attemptResponses.isEmpty() ? null
						: attemptResponses.get(attemptResponses.size() - 1);
		return new PaymentResponse(row.id(), row.amount(), row.currency(), row.status(), row.description(),
				row.customerEmail(), row.metadataJson(), row.amountRefunded(), row.feeAmount(), row.netAmount(),
				latest, attemptResponses, row.createdAt(), row.updatedAt());
	}

	private PaymentAttemptResponse toAttemptResponse(PaymentAttemptRow a) {
		PaymentAttemptResponse.CardSummary card =
				"card".equals(a.method()) ? new PaymentAttemptResponse.CardSummary(a.cardBrand(), a.cardLast4())
						: null;
		PaymentAttemptResponse.UpiSummary upi =
				"upi".equals(a.method()) ? new PaymentAttemptResponse.UpiSummary(a.upiVpa()) : null;
		return new PaymentAttemptResponse(a.id(), a.method(), a.status(), a.failureCode(), card, upi, a.createdAt(),
				a.completedAt());
	}

	private static ApiException validation(String message, String param) {
		return ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "validation_error",
				message, param);
	}
}
