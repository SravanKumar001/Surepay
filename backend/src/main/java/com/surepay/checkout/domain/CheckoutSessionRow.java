package com.surepay.checkout.domain;

import java.time.Instant;

public record CheckoutSessionRow(
		String id,
		String merchantId,
		String paymentId,
		String paymentLinkId,
		String successUrl,
		String cancelUrl,
		String status,
		Instant expiresAt,
		Instant createdAt,
		Instant updatedAt) {
}
