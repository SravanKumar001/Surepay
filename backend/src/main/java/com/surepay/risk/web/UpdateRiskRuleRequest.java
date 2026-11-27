package com.surepay.risk.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record UpdateRiskRuleRequest(
		@NotNull Boolean enabled,
		@NotBlank String action,
		Long thresholdAmount,
		Integer thresholdCount,
		Integer windowSeconds) {
}
