package com.surepay.checkout.web;

import java.time.Instant;

public record PaymentLinkResponse(
		String id,
		String slug,
		String url,
		String title,
		String description,
		long amount,
		String currency,
		boolean active,
		long successfulCount,
		long successfulTotal,
		Instant createdAt,
		Instant updatedAt) {
}
