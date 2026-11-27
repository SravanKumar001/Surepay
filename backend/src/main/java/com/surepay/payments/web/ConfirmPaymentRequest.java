package com.surepay.payments.web;

import jakarta.validation.constraints.NotBlank;

public record ConfirmPaymentRequest(@NotBlank String method, CardDetails card, UpiDetails upi) {

	public record CardDetails(@NotBlank String number, int expMonth, int expYear, @NotBlank String cvc) {
	}

	public record UpiDetails(@NotBlank String vpa) {
	}
}
