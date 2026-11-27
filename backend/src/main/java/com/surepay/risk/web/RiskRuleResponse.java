package com.surepay.risk.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record RiskRuleResponse(
		String type,
		boolean enabled,
		String action,
		Long thresholdAmount,
		Integer thresholdCount,
		Integer windowSeconds,
		Instant updatedAt) {
}
