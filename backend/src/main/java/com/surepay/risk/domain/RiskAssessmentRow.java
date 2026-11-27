package com.surepay.risk.domain;

import java.time.Instant;

public record RiskAssessmentRow(
		String id,
		String merchantId,
		String attemptId,
		String paymentId,
		String instrumentFingerprint,
		String outcome,
		String matchedRulesJson,
		String reviewStatus,
		Instant reviewedAt,
		String reviewedBy,
		Instant createdAt) {
}
