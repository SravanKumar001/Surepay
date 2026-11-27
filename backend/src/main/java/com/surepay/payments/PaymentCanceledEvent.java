package com.surepay.payments;

/** Published synchronously when a payment is canceled (docs/PRODUCT.md FR-WH.2). */
public record PaymentCanceledEvent(String merchantId, String paymentId, long amount, String currency) {
}
