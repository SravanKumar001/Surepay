package com.surepay.checkout;

import com.surepay.checkout.domain.CheckoutSessionRow;
import com.surepay.checkout.domain.PaymentLinkRow;
import com.surepay.checkout.repo.CheckoutSessionRepository;
import com.surepay.checkout.repo.PaymentLinkRepository;
import com.surepay.identity.repo.MerchantRepository;
import com.surepay.payments.ConfirmPaymentRequest;
import com.surepay.payments.PaymentService;
import com.surepay.payments.domain.PaymentAttemptRow;
import com.surepay.payments.domain.PaymentRow;
import com.surepay.shared.id.IdGenerator;
import com.surepay.shared.web.ApiException;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The public, unauthenticated half of checkout (docs/ARCHITECTURE.md
 * section 7, Auth column "P"). Every lookup is by the session id or link
 * slug the payer already holds — never by a merchant-supplied id — so one
 * payer can only ever reach their own session or an active link.
 */
@Service
public class PayerCheckoutService {

	private final CheckoutSessionRepository sessions;
	private final PaymentLinkRepository links;
	private final PaymentService paymentService;
	private final MerchantRepository merchants;

	public PayerCheckoutService(CheckoutSessionRepository sessions, PaymentLinkRepository links,
			PaymentService paymentService, MerchantRepository merchants) {
		this.sessions = sessions;
		this.links = links;
		this.paymentService = paymentService;
		this.merchants = merchants;
	}

	public record PublicSession(
			CheckoutSessionRow session, PaymentRow payment, PaymentAttemptRow latestAttempt, String merchantName) {
	}

	public PublicSession getSession(String id) {
		CheckoutSessionRow session = sessions.findById(id).orElseThrow(CheckoutService::notFound);
		PaymentRow payment = paymentService.get(session.merchantId(), session.paymentId());
		List<PaymentAttemptRow> attempts = paymentService.attemptsFor(session.merchantId(), session.paymentId());
		String merchantName = merchants.findName(session.merchantId()).orElse("");
		PaymentAttemptRow latest = attempts.isEmpty() ? null : attempts.get(attempts.size() - 1);
		return new PublicSession(session, payment, latest, merchantName);
	}

	public PaymentService.ConfirmedWithAttempt confirm(String sessionId, ConfirmPaymentRequest body) {
		CheckoutSessionRow session = requirePayable(sessionId);
		if ("card".equals(body.method())) {
			if (body.card() == null) {
				throw validation("card details are required for method \"card\"", "card");
			}
			var c = body.card();
			return paymentService.confirmCard(session.merchantId(), session.paymentId(), c.number(), c.expMonth(),
					c.expYear(), c.cvc());
		}
		if ("upi".equals(body.method())) {
			if (body.upi() == null) {
				throw validation("upi details are required for method \"upi\"", "upi");
			}
			return paymentService.confirmUpi(session.merchantId(), session.paymentId(), body.upi().vpa());
		}
		throw validation("method must be \"card\" or \"upi\"", "method");
	}

	private CheckoutSessionRow requirePayable(String sessionId) {
		CheckoutSessionRow session = sessions.findById(sessionId).orElseThrow(CheckoutService::notFound);
		if (!"open".equals(session.status()) || !session.expiresAt().isAfter(Instant.now())) {
			throw ApiException.of(HttpStatus.CONFLICT, "invalid_request_error", "checkout_session_not_payable",
					"This checkout session can no longer be paid");
		}
		return session;
	}

	public record PublicLink(PaymentLinkRow link, String merchantName) {
	}

	public PublicLink getLink(String slug) {
		PaymentLinkRow link = links.findBySlug(slug).filter(PaymentLinkRow::active)
				.orElseThrow(CheckoutService::notFound);
		return new PublicLink(link, merchants.findName(link.merchantId()).orElse(""));
	}

	@Transactional
	public CheckoutSessionRow createSessionFromLink(String slug) {
		PaymentLinkRow link = links.findBySlug(slug).filter(PaymentLinkRow::active)
				.orElseThrow(CheckoutService::notFound);
		PaymentRow payment = paymentService.create(link.merchantId(), link.amount(), link.title(), null, null,
				"payment_link");
		String id = IdGenerator.next("cs_test");
		sessions.insert(id, link.merchantId(), payment.id(), link.id(), null, null,
				Instant.now().plus(CheckoutService.SESSION_TTL));
		return sessions.findById(id).orElseThrow();
	}

	private static ApiException validation(String message, String param) {
		return ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "validation_error",
				message, param);
	}
}
