package com.surepay.checkout.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/**
 * docs/ROADMAP.md 05.5: no merchant-private data — no merchant id, customer
 * email, metadata or fee. Only what the payer's own browser needs to pay.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PublicSessionResponse(
		String id,
		String merchantName,
		long amount,
		String currency,
		String description,
		String status,
		String successUrl,
		String cancelUrl,
		Instant expiresAt,
		PublicAttemptResponse latestAttempt) {
}
