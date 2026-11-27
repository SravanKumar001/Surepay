package com.surepay.webhooks.domain;

import java.time.Instant;

public record WebhookDeliveryAttemptRow(
		long id, String merchantId, String deliveryId, Integer responseStatus, String error, int durationMs,
		Instant createdAt) {
}
