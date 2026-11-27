package com.surepay.payments.repo;

import java.time.Instant;

/** docs/PRODUCT.md FR-TXN.2: status, method, date range and amount; search by payment id or customer email. */
public record PaymentFilters(
		String status, String method, Instant createdGte, Instant createdLte, Long amountGte, Long amountLte,
		String q) {

	public static PaymentFilters none() {
		return new PaymentFilters(null, null, null, null, null, null, null);
	}
}
