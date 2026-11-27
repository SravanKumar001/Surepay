package com.surepay.checkout.domain;

import java.time.Instant;

public record PaymentLinkRow(
		String id,
		String merchantId,
		String slug,
		String title,
		String description,
		long amount,
		String currency,
		boolean active,
		Instant createdAt,
		Instant updatedAt) {
}
