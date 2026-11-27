package com.surepay.refunds;

/** Published synchronously when a refund succeeds (docs/PRODUCT.md FR-WH.2). Refunds never fail once created. */
public record RefundSucceededEvent(String merchantId, String refundId, String paymentId, long amount, String reason) {
}
