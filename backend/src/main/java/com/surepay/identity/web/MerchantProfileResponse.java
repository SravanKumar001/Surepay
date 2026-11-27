package com.surepay.identity.web;

import java.time.Instant;

public record MerchantProfileResponse(
		String id, String name, int cardFeeBps, int upiFeeBps, Instant createdAt) {
}
