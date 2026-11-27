package com.surepay.payments;

/** docs/ARCHITECTURE.md section 6 "Payment state machine". */
public enum PaymentStatus {
	REQUIRES_PAYMENT_METHOD("requires_payment_method"),
	PROCESSING("processing"),
	SUCCEEDED("succeeded"),
	CANCELED("canceled");

	private final String value;

	PaymentStatus(String value) {
		this.value = value;
	}

	public String value() {
		return value;
	}
}
