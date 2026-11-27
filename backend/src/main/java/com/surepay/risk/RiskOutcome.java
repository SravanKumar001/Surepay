package com.surepay.risk;

/** docs/PRODUCT.md FR-RISK.2. */
public enum RiskOutcome {
	ALLOW("allow"),
	FLAG("flag"),
	BLOCK("block");

	private final String value;

	RiskOutcome(String value) {
		this.value = value;
	}

	public String value() {
		return value;
	}
}
