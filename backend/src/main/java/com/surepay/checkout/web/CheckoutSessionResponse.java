package com.surepay.checkout.web;

import java.time.Instant;

public record CheckoutSessionResponse(
		String id,
		String url,
		String paymentId,
		String status,
		long amount,
		String currency,
		String successUrl,
		String cancelUrl,
		Instant expiresAt,
		Instant createdAt) {
}
