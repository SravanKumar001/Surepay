package com.surepay.identity.domain;

import java.time.Instant;

public record MerchantUserRow(
		String id, String merchantId, String email, String passwordHash, String role, Instant createdAt) {
}
