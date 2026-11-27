package com.surepay.checkout.web;

import com.surepay.checkout.CheckoutService;
import com.surepay.checkout.domain.CheckoutSessionRow;
import com.surepay.checkout.domain.PaymentLinkRow;
import com.surepay.checkout.repo.PaymentLinkRepository;
import com.surepay.payments.PaymentService;
import com.surepay.payments.domain.PaymentRow;
import com.surepay.shared.context.MerchantContext;
import com.surepay.shared.context.MerchantPrincipal;
import com.surepay.shared.idempotency.IdempotencyOutcome;
import com.surepay.shared.idempotency.IdempotencyService;
import com.surepay.shared.web.ListResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

/** Merchant-authenticated checkout: creating sessions and managing payment links (docs/PRODUCT.md FR-CHK, FR-LINK). */
@RestController
public class CheckoutController {

	private final CheckoutService checkoutService;
	private final PaymentService paymentService;
	private final IdempotencyService idempotency;
	private final ObjectMapper json;

	public CheckoutController(CheckoutService checkoutService, PaymentService paymentService,
			IdempotencyService idempotency, ObjectMapper json) {
		this.checkoutService = checkoutService;
		this.paymentService = paymentService;
		this.idempotency = idempotency;
		this.json = json;
	}

	@PostMapping("/v1/checkout/sessions")
	public ResponseEntity<String> createSession(@RequestHeader("Idempotency-Key") String idempotencyKey,
			@Valid @RequestBody CreateCheckoutSessionRequest body, HttpServletRequest request) {
		MerchantPrincipal principal = MerchantContext.require();
		return respond(idempotency.execute(principal.merchantId(), "api", idempotencyKey, request.getMethod(),
				request.getRequestURI(), json.writeValueAsString(body), () -> {
					CheckoutSessionRow session = checkoutService.createSession(principal.merchantId(), body.amount(),
							body.description(), body.successUrl(), body.cancelUrl());
					return new IdempotencyOutcome(200, json.writeValueAsString(toSessionResponse(session)));
				}));
	}

	@GetMapping("/v1/checkout/sessions/{id}")
	public CheckoutSessionResponse getSession(@PathVariable String id) {
		MerchantPrincipal principal = MerchantContext.require();
		return toSessionResponse(checkoutService.getSessionForMerchant(principal.merchantId(), id));
	}

	@PostMapping("/v1/payment_links")
	public ResponseEntity<String> createLink(@RequestHeader("Idempotency-Key") String idempotencyKey,
			@Valid @RequestBody CreatePaymentLinkRequest body, HttpServletRequest request) {
		MerchantPrincipal principal = MerchantContext.require();
		return respond(idempotency.execute(principal.merchantId(), "api", idempotencyKey, request.getMethod(),
				request.getRequestURI(), json.writeValueAsString(body), () -> {
					PaymentLinkRow link = checkoutService.createLink(principal.merchantId(), body.title(),
							body.description(), body.amount());
					return new IdempotencyOutcome(200, json.writeValueAsString(toLinkResponse(link)));
				}));
	}

	@GetMapping("/v1/payment_links")
	public ListResponse<PaymentLinkResponse> listLinks() {
		MerchantPrincipal principal = MerchantContext.require();
		var data = checkoutService.listLinks(principal.merchantId()).stream().map(this::toLinkResponse).toList();
		return new ListResponse<>(data, false);
	}

	@GetMapping("/v1/payment_links/{id}")
	public PaymentLinkResponse getLink(@PathVariable String id) {
		MerchantPrincipal principal = MerchantContext.require();
		return toLinkResponse(checkoutService.getLink(principal.merchantId(), id));
	}

	@PatchMapping("/v1/payment_links/{id}")
	public PaymentLinkResponse updateLink(@PathVariable String id, @Valid @RequestBody UpdatePaymentLinkRequest body) {
		MerchantPrincipal principal = MerchantContext.require();
		return toLinkResponse(checkoutService.updateLink(principal.merchantId(), id, body.title(),
				body.description(), body.active()));
	}

	private ResponseEntity<String> respond(IdempotencyOutcome outcome) {
		HttpHeaders headers = new HttpHeaders();
		if (outcome.replayed()) {
			headers.add("Idempotent-Replayed", "true");
		}
		return ResponseEntity.status(outcome.status()).headers(headers).contentType(MediaType.APPLICATION_JSON)
				.body(outcome.bodyJson());
	}

	private CheckoutSessionResponse toSessionResponse(CheckoutSessionRow session) {
		PaymentRow payment = paymentService.get(session.merchantId(), session.paymentId());
		return new CheckoutSessionResponse(session.id(), checkoutService.sessionUrl(session.id()), payment.id(),
				session.status(), payment.amount(), payment.currency(), session.successUrl(), session.cancelUrl(),
				session.expiresAt(), session.createdAt());
	}

	private PaymentLinkResponse toLinkResponse(PaymentLinkRow link) {
		PaymentLinkRepository.Stats stats = checkoutService.statsFor(link.id());
		return new PaymentLinkResponse(link.id(), link.slug(), checkoutService.linkUrl(link.slug()), link.title(),
				link.description(), link.amount(), link.currency(), link.active(), stats.successfulCount(),
				stats.successfulTotal(), link.createdAt(), link.updatedAt());
	}
}
