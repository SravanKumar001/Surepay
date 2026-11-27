package com.surepay.webhooks.domain;

import java.time.Instant;

public record WebhookEndpointRow(
		String id,
		String merchantId,
		String url,
		String enabledEventsJson,
		byte[] secretCiphertext,
		byte[] secretNonce,
		boolean enabled,
		Instant deletedAt,
		Instant createdAt,
		Instant updatedAt) {
}
