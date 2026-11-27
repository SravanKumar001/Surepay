package com.surepay.webhooks.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/** {@code secret} is present only on create and rotate (docs/ARCHITECTURE.md section 7). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WebhookEndpointResponse(
		String id, String url, List<String> enabledEvents, String secret, boolean enabled, Instant createdAt,
		Instant updatedAt) {
}
