package com.surepay.identity.domain;

import java.time.Instant;

public record RefreshTokenRow(
		String id,
		String merchantId,
		String userId,
		String tokenHash,
		String familyId,
		Instant expiresAt,
		Instant revokedAt,
		String replacedById) {

	public boolean isUsable(Instant now) {
		return revokedAt == null && expiresAt.isAfter(now);
	}
}
