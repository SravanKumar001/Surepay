package com.surepay.webhooks.domain;

import java.time.Instant;

public record WebhookDeliveryRow(
		String id,
		String merchantId,
		String eventId,
		String endpointId,
		String status,
		int attemptCount,
		Instant nextAttemptAt,
		Instant lockedUntil,
		Instant createdAt,
		Instant updatedAt) {
}
