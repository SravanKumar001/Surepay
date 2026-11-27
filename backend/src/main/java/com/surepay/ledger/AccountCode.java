package com.surepay.ledger;

/** The three system accounts every merchant posts against (docs/ARCHITECTURE.md section 5 "ledger"). */
public enum AccountCode {
	PROCESSOR_CLEARING("processor_clearing", "asset"),
	MERCHANT_PAYABLE("merchant_payable", "liability"),
	PLATFORM_FEE_REVENUE("platform_fee_revenue", "revenue");

	private final String code;
	private final String type;

	AccountCode(String code, String type) {
		this.code = code;
		this.type = type;
	}

	public String code() {
		return code;
	}

	public String type() {
		return type;
	}
}
