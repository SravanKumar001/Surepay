package com.surepay.payments.domain;

import java.time.Instant;

public record PaymentRow(
		String id,
		String merchantId,
		long amount,
		String currency,
		String status,
		String source,
		String description,
		String customerEmail,
		String metadataJson,
		long amountRefunded,
		long feeAmount,
		Instant succeededAt,
		Instant canceledAt,
		Instant createdAt,
		Instant updatedAt) {

	public long netAmount() {
		return "succeeded".equals(status) ? amount - feeAmount - amountRefunded : 0;
	}
}
