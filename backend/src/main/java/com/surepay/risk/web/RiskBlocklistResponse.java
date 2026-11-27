package com.surepay.risk.web;

import java.time.Instant;

public record RiskBlocklistResponse(String id, String kind, String value, Instant createdAt) {
}
