package com.surepay.risk.domain;

import java.time.Instant;

public record RiskRuleRow(
		String merchantId,
		String type,
		boolean enabled,
		String action,
		Long thresholdAmount,
		Integer thresholdCount,
		Integer windowSeconds,
		Instant createdAt,
		Instant updatedAt) {
}
