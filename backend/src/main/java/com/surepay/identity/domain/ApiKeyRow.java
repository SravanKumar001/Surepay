package com.surepay.identity.domain;

import java.time.Instant;

public record ApiKeyRow(
		String id,
		String merchantId,
		String name,
		String secretHash,
		String prefix,
		String last4,
		Instant lastUsedAt,
		Instant revokedAt,
		Instant createdAt) {
}
