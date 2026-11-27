package com.surepay.checkout;

import com.surepay.checkout.domain.CheckoutSessionRow;
import com.surepay.checkout.repo.CheckoutSessionRepository;
import com.surepay.payments.PaymentService;
import com.surepay.payments.domain.PaymentRow;
import com.surepay.shared.web.ApiException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Expires checkout sessions past their 30-minute window — but only once no
 * attempt is still processing, so an in-flight UPI collect is still
 * resolved (docs/PRODUCT.md FR-CHK.5). Runs independently of any request,
 * the same way {@code UpiResolver} does.
 */
@Component
public class CheckoutSessionExpirer {

	private static final int BATCH_SIZE = 50;

	private final CheckoutSessionRepository sessions;
	private final PaymentService paymentService;

	public CheckoutSessionExpirer(CheckoutSessionRepository sessions, PaymentService paymentService) {
		this.sessions = sessions;
		this.paymentService = paymentService;
	}

	@Scheduled(fixedDelay = 5000)
	public void expireDue() {
		for (CheckoutSessionRow session : sessions.findExpiredOpenSessions(BATCH_SIZE)) {
			expireOne(session);
		}
	}

	@Transactional
	void expireOne(CheckoutSessionRow session) {
		PaymentRow payment = paymentService.get(session.merchantId(), session.paymentId());
		if ("processing".equals(payment.status())) {
			return; // a UPI attempt is in flight; the resolver finishes it, a later tick revisits
		}
		if ("requires_payment_method".equals(payment.status())) {
			try {
				paymentService.cancel(session.merchantId(), session.paymentId());
			} catch (ApiException alreadyMovedOn) {
				// e.g. cancelled independently from the dashboard; still expire the session below
			}
		}
		sessions.markExpired(session.id());
	}
}
