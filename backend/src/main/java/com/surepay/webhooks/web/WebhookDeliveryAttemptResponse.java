package com.surepay.webhooks.web;

import java.time.Instant;

public record WebhookDeliveryAttemptResponse(Integer responseStatus, String error, int durationMs, Instant createdAt) {
}
