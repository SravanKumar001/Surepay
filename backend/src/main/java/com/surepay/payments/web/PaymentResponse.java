package com.surepay.payments.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonRawValue;
import java.time.Instant;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PaymentResponse(
		String id,
		long amount,
		String currency,
		String status,
		String description,
		String customerEmail,
		@JsonRawValue String metadata,
		long amountRefunded,
		long feeAmount,
		long netAmount,
		PaymentAttemptResponse latestAttempt,
		List<PaymentAttemptResponse> attempts,
		Instant createdAt,
		Instant updatedAt) {
}
