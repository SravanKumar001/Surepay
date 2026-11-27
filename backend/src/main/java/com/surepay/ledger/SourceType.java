package com.surepay.ledger;

/** What a ledger transaction was posted for (docs/ARCHITECTURE.md section 5 "ledger"). */
public enum SourceType {
	PAYMENT("payment"),
	REFUND("refund");

	private final String value;

	SourceType(String value) {
		this.value = value;
	}

	public String value() {
		return value;
	}
}
