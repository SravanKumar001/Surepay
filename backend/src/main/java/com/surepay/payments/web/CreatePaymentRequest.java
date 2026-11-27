package com.surepay.payments.web;

import jakarta.validation.constraints.NotNull;
import java.util.Map;

public record CreatePaymentRequest(
		@NotNull Long amount, String currency, String description, String customerEmail,
		Map<String, Object> metadata) {
}
