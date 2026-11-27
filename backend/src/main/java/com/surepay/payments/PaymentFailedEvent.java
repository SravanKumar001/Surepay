package com.surepay.payments;

/** Published synchronously when a confirm attempt fails or is blocked by risk (docs/PRODUCT.md FR-WH.2). */
public record PaymentFailedEvent(
		String merchantId, String paymentId, String attemptId, long amount, String currency, String failureCode) {
}
