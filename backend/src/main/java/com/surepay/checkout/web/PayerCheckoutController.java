package com.surepay.checkout.web;

import com.surepay.checkout.PayerCheckoutService;
import com.surepay.checkout.PayerCheckoutService.PublicLink;
import com.surepay.checkout.PayerCheckoutService.PublicSession;
import com.surepay.checkout.domain.CheckoutSessionRow;
import com.surepay.payments.ConfirmPaymentRequest;
import com.surepay.shared.idempotency.IdempotencyOutcome;
import com.surepay.shared.idempotency.IdempotencyService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

/** The payer's own, unauthenticated API (docs/ARCHITECTURE.md section 7, Auth column "P"). */
@RestController
public class PayerCheckoutController {

	private final PayerCheckoutService payerCheckout;
	private final IdempotencyService idempotency;
	private final ObjectMapper json;

	public PayerCheckoutController(PayerCheckoutService payerCheckout, IdempotencyService idempotency,
			ObjectMapper json) {
		this.payerCheckout = payerCheckout;
		this.idempotency = idempotency;
		this.json = json;
	}

	@GetMapping("/checkout/v1/sessions/{id}")
	public PublicSessionResponse getSession(@PathVariable String id) {
		return toResponse(payerCheckout.getSession(id));
	}

	@PostMapping("/checkout/v1/sessions/{id}/confirm")
	public ResponseEntity<String> confirm(@PathVariable String id,
			@RequestHeader("Idempotency-Key") String idempotencyKey, @Valid @RequestBody ConfirmPaymentRequest body,
			HttpServletRequest request) {
		// Scoped per session (docs/ARCHITECTURE.md section 6 "Idempotency"), not per
		// merchant: a payer has no account, only the session id as a capability.
		String merchantId = payerCheckout.getSession(id).session().merchantId();
		return respond(idempotency.execute(merchantId, "checkout:" + id, idempotencyKey, request.getMethod(),
				request.getRequestURI(), json.writeValueAsString(body), () -> {
					payerCheckout.confirm(id, body);
					// Re-read through the normal path so the response reflects the fully
					// committed state (session status included), not just the attempt itself.
					return new IdempotencyOutcome(200, json.writeValueAsString(toResponse(payerCheckout.getSession(id))));
				}));
	}

	@GetMapping("/checkout/v1/links/{slug}")
	public PublicLinkResponse getLink(@PathVariable String slug) {
		PublicLink link = payerCheckout.getLink(slug);
		return new PublicLinkResponse(link.link().title(), link.link().description(), link.link().amount(),
				link.link().currency(), link.merchantName());
	}

	@PostMapping("/checkout/v1/links/{slug}/sessions")
	public PublicSessionResponse createSessionFromLink(@PathVariable String slug) {
		CheckoutSessionRow session = payerCheckout.createSessionFromLink(slug);
		return toResponse(payerCheckout.getSession(session.id()));
	}

	private ResponseEntity<String> respond(IdempotencyOutcome outcome) {
		HttpHeaders headers = new HttpHeaders();
		if (outcome.replayed()) {
			headers.add("Idempotent-Replayed", "true");
		}
		return ResponseEntity.status(outcome.status()).headers(headers).contentType(MediaType.APPLICATION_JSON)
				.body(outcome.bodyJson());
	}

	private PublicSessionResponse toResponse(PublicSession s) {
		PublicAttemptResponse latest = s.latestAttempt() == null ? null
				: new PublicAttemptResponse(s.latestAttempt().method(), s.latestAttempt().status(),
						s.latestAttempt().failureCode(), s.latestAttempt().cardBrand(), s.latestAttempt().cardLast4(),
						s.latestAttempt().upiVpa());
		return new PublicSessionResponse(s.session().id(), s.merchantName(), s.payment().amount(),
				s.payment().currency(), s.payment().description(), s.session().status(), s.session().successUrl(),
				s.session().cancelUrl(), s.session().expiresAt(), latest);
	}
}
