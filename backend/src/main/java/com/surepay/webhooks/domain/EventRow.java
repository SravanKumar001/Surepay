package com.surepay.webhooks.domain;

import java.time.Instant;

public record EventRow(
		String id, String merchantId, String type, String objectId, String paymentId, String dataJson,
		Instant createdAt) {
}
