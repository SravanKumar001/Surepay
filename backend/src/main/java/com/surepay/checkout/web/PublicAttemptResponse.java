package com.surepay.checkout.web;

import com.fasterxml.jackson.annotation.JsonInclude;

/** docs/ROADMAP.md 05.5: a payer-safe view of an attempt — no fingerprint, no internal ids. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PublicAttemptResponse(String method, String status, String failureCode, String cardBrand,
		String cardLast4, String upiVpa) {
}
