package com.surepay.refunds.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record RefundResponse(
		String id,
		String paymentId,
		long amount,
		String reason,
		String status,
		Instant createdAt) {
}
