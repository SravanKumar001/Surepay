package com.surepay.payments;

public enum Method {
	CARD("card"),
	UPI("upi");

	private final String value;

	Method(String value) {
		this.value = value;
	}

	public String value() {
		return value;
	}
}
