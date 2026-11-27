package com.surepay.payments;

/**
 * Published synchronously, in the same transaction, when a payment
 * succeeds (docs/ARCHITECTURE.md section 2: "payments ... publish
 * application events"; section 6: "checkout listens for payment.succeeded
 * in the same transaction to complete its session"). A plain
 * {@code @EventListener} (not {@code @TransactionalEventListener}) is what
 * keeps a listener in the same transaction as the publish.
 */
public record PaymentSucceededEvent(
		String merchantId, String paymentId, long amount, String currency, long feeAmount, long netAmount) {
}
