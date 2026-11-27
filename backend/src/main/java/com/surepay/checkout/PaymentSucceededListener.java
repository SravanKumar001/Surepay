package com.surepay.checkout;

import com.surepay.checkout.repo.CheckoutSessionRepository;
import com.surepay.payments.PaymentSucceededEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Completes a session the moment its payment succeeds, in the same
 * transaction (docs/ARCHITECTURE.md section 6: "checkout listens for
 * payment.succeeded in the same transaction to complete its session"). A
 * plain {@code @EventListener} runs synchronously in the publisher's own
 * thread and transaction — a {@code @TransactionalEventListener} would not.
 * A no-op for payments that have no checkout session at all (most of them).
 */
@Component
public class PaymentSucceededListener {

	private final CheckoutSessionRepository sessions;

	public PaymentSucceededListener(CheckoutSessionRepository sessions) {
		this.sessions = sessions;
	}

	@EventListener
	public void onPaymentSucceeded(PaymentSucceededEvent event) {
		sessions.findByPaymentId(event.paymentId()).ifPresent(session -> sessions.markCompleted(session.id()));
	}
}
