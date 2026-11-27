package com.surepay.risk.domain;

import java.time.Instant;

public record RiskBlocklistRow(String id, String merchantId, String kind, String value, Instant createdAt) {
}
