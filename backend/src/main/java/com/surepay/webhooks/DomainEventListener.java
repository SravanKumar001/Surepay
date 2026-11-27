package com.surepay.webhooks;

import com.surepay.payments.PaymentCanceledEvent;
import com.surepay.payments.PaymentFailedEvent;
import com.surepay.payments.PaymentSucceededEvent;
import com.surepay.payments.RiskFlaggedEvent;
import com.surepay.refunds.RefundSucceededEvent;
import java.util.Map;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * A plain {@code @EventListener} (not {@code @TransactionalEventListener}),
 * so each of these runs on the same thread, in the same transaction, as the
 * {@code payments}/{@code refunds} code that published it — required for
 * the transactional-outbox guarantee in {@link WebhookEventService#record}.
 */
@Component
public class DomainEventListener {

	private final WebhookEventService webhookEvents;

	public DomainEventListener(WebhookEventService webhookEvents) {
		this.webhookEvents = webhookEvents;
	}

	@EventListener
	public void onPaymentSucceeded(PaymentSucceededEvent event) {
		webhookEvents.record(event.merchantId(), "payment.succeeded", event.paymentId(), event.paymentId(),
				Map.of("id", event.paymentId(), "amount", event.amount(), "currency", event.currency(),
						"status", "succeeded", "fee_amount", event.feeAmount(), "net_amount", event.netAmount()));
	}

	@EventListener
	public void onPaymentFailed(PaymentFailedEvent event) {
		webhookEvents.record(event.merchantId(), "payment.failed", event.paymentId(), event.paymentId(),
				Map.of("id", event.paymentId(), "amount", event.amount(), "currency", event.currency(),
						"status", "requires_payment_method", "latest_attempt",
						Map.of("id", event.attemptId(), "failure_code", event.failureCode())));
	}

	@EventListener
	public void onPaymentCanceled(PaymentCanceledEvent event) {
		webhookEvents.record(event.merchantId(), "payment.canceled", event.paymentId(), event.paymentId(),
				Map.of("id", event.paymentId(), "amount", event.amount(), "currency", event.currency(),
						"status", "canceled"));
	}

	@EventListener
	public void onRefundSucceeded(RefundSucceededEvent event) {
		webhookEvents.record(event.merchantId(), "refund.succeeded", event.refundId(), event.paymentId(),
				Map.of("id", event.refundId(), "payment_id", event.paymentId(), "amount", event.amount(),
						"reason", event.reason() == null ? "" : event.reason(), "status", "succeeded"));
	}

	@EventListener
	public void onRiskFlagged(RiskFlaggedEvent event) {
		webhookEvents.record(event.merchantId(), "risk.flagged", event.attemptId(), event.paymentId(),
				Map.of("attempt_id", event.attemptId(), "payment_id", event.paymentId(), "outcome", "flag",
						"matched_rules", event.matchedRules()));
	}
}
