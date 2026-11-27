package com.surepay.payments;

import jakarta.validation.constraints.NotBlank;

/** Shared by the merchant and the payer confirm endpoints (docs/ARCHITECTURE.md section 7). */
public record ConfirmPaymentRequest(@NotBlank String method, CardDetails card, UpiDetails upi) {

	public record CardDetails(@NotBlank String number, int expMonth, int expYear, @NotBlank String cvc) {
	}

	public record UpiDetails(@NotBlank String vpa) {
	}
}
