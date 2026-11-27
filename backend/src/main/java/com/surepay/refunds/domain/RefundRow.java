package com.surepay.refunds.domain;

import java.time.Instant;

public record RefundRow(
		String id,
		String merchantId,
		String paymentId,
		long amount,
		String reason,
		String status,
		Instant createdAt) {
}
