package com.surepay.payments.domain;

import java.time.Instant;

public record PaymentAttemptRow(
		String id,
		String merchantId,
		String paymentId,
		String method,
		String status,
		String failureCode,
		String cardBrand,
		String cardLast4,
		Integer cardExpMonth,
		Integer cardExpYear,
		String upiVpa,
		String instrumentFingerprint,
		Instant resolveAt,
		Instant completedAt,
		Instant createdAt) {
}
