package com.surepay.refunds.web;

import com.surepay.refunds.RefundService;
import com.surepay.refunds.domain.RefundRow;
import com.surepay.shared.context.MerchantContext;
import com.surepay.shared.context.MerchantPrincipal;
import com.surepay.shared.idempotency.IdempotencyOutcome;
import com.surepay.shared.idempotency.IdempotencyService;
import com.surepay.shared.web.ListResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpHeaders;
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

/** Full and partial refunds (docs/PRODUCT.md FR-REF). */
@RestController
@RequestMapping("/v1/refunds")
public class RefundController {

	private final RefundService refundService;
	private final IdempotencyService idempotency;
	private final ObjectMapper json;

	public RefundController(RefundService refundService, IdempotencyService idempotency, ObjectMapper json) {
		this.refundService = refundService;
		this.idempotency = idempotency;
		this.json = json;
	}

	@PostMapping
	public ResponseEntity<String> create(@RequestHeader("Idempotency-Key") String idempotencyKey,
			@Valid @RequestBody CreateRefundRequest body, HttpServletRequest request) {
		MerchantPrincipal principal = MerchantContext.require();
		return respond(idempotency.execute(principal.merchantId(), "api", idempotencyKey, request.getMethod(),
				request.getRequestURI(), json.writeValueAsString(body), () -> {
					RefundRow row = refundService.create(principal.merchantId(), body.paymentId(), body.amount(),
							body.reason());
					return new IdempotencyOutcome(200, json.writeValueAsString(toResponse(row)));
				}));
	}

	@GetMapping("/{id}")
	public RefundResponse get(@PathVariable String id) {
		MerchantPrincipal principal = MerchantContext.require();
		return toResponse(refundService.get(principal.merchantId(), id));
	}

	@GetMapping
	public ListResponse<RefundResponse> list(
			@RequestParam(defaultValue = "20") int limit,
			@RequestParam(name = "starting_after", required = false) String startingAfter,
			@RequestParam(name = "payment_id", required = false) String paymentId) {
		MerchantPrincipal principal = MerchantContext.require();
		int pageSize = Math.min(Math.max(limit, 1), 100);
		List<RefundRow> rows = refundService.list(principal.merchantId(), paymentId, startingAfter, pageSize + 1);
		boolean hasMore = rows.size() > pageSize;
		var page = (hasMore ? rows.subList(0, pageSize) : rows).stream().map(this::toResponse).toList();
		return new ListResponse<>(page, hasMore);
	}

	private ResponseEntity<String> respond(IdempotencyOutcome outcome) {
		HttpHeaders headers = new HttpHeaders();
		if (outcome.replayed()) {
			headers.add("Idempotent-Replayed", "true");
		}
		return ResponseEntity.status(outcome.status()).headers(headers).contentType(MediaType.APPLICATION_JSON)
				.body(outcome.bodyJson());
	}

	private RefundResponse toResponse(RefundRow row) {
		return new RefundResponse(row.id(), row.paymentId(), row.amount(), row.reason(), row.status(),
				row.createdAt());
	}
}
