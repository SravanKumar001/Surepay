package com.surepay.payments.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PaymentAttemptResponse(
		String id,
		String method,
		String status,
		String failureCode,
		CardSummary card,
		UpiSummary upi,
		Instant createdAt,
		Instant completedAt) {

	public record CardSummary(String brand, String last4) {
	}

	public record UpiSummary(String vpa) {
	}
}
