package com.surepay.identity.domain;

import java.time.Instant;

public record AuditLogRow(
		long id, String merchantId, String userId, String eventType, String ipAddress, String userAgent,
		String metadataJson, Instant createdAt) {
}
