package com.surepay.webhooks.web;

import com.fasterxml.jackson.annotation.JsonRawValue;
import java.time.Instant;

public record EventResponse(
		String id, String type, String objectId, String paymentId, @JsonRawValue String data, Instant createdAt) {
}
