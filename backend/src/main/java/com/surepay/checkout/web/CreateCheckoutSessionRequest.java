package com.surepay.checkout.web;

import jakarta.validation.constraints.NotNull;

public record CreateCheckoutSessionRequest(
		@NotNull Long amount, String currency, String description, String successUrl, String cancelUrl) {
}
