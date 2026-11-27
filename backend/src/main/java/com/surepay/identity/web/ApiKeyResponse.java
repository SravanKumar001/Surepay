package com.surepay.identity.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/** {@code secret} is present only on the response to creation; never shown again. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiKeyResponse(
		String id, String name, String prefix, String last4, String secret, Instant lastUsedAt,
		Instant createdAt) {

	public static ApiKeyResponse withoutSecret(
			String id, String name, String prefix, String last4, Instant lastUsedAt, Instant createdAt) {
		return new ApiKeyResponse(id, name, prefix, last4, null, lastUsedAt, createdAt);
	}
}
