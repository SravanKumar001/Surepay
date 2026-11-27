package com.surepay.shared.idempotency;

import java.time.Instant;

public record IdempotencyKeyRow(
		String merchantId,
		String scope,
		String key,
		String requestHash,
		Integer responseStatus,
		String responseBodyJson,
		Instant expiresAt,
		Instant createdAt) {
}
