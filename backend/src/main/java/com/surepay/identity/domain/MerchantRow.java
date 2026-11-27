package com.surepay.identity.domain;

import java.time.Instant;

public record MerchantRow(String id, String name, int cardFeeBps, int upiFeeBps, Instant createdAt) {
}
