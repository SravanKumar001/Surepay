package com.surepay.risk.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonRawValue;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record RiskAssessmentResponse(
		String id,
		String attemptId,
		String paymentId,
		String instrumentFingerprint,
		String outcome,
		@JsonRawValue String matchedRules,
		String reviewStatus,
		Instant reviewedAt,
		String reviewedBy,
		Instant createdAt) {
}
