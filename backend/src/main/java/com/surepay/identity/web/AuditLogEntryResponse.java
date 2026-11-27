package com.surepay.identity.web;

import com.fasterxml.jackson.annotation.JsonRawValue;
import java.time.Instant;

public record AuditLogEntryResponse(
		long id, String eventType, String ipAddress, String userAgent,
		@JsonRawValue String metadata, Instant createdAt) {
}
