package com.surepay.webhooks.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record WebhookDeliveryResponse(
		String id,
		String eventId,
		String endpointId,
		String status,
		int attemptCount,
		Instant nextAttemptAt,
		List<WebhookDeliveryAttemptResponse> attempts,
		Instant createdAt,
		Instant updatedAt) {
}
