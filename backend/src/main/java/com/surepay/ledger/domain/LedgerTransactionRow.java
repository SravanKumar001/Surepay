package com.surepay.ledger.domain;

import java.time.Instant;

public record LedgerTransactionRow(
		String id,
		String merchantId,
		String sourceType,
		String sourceId,
		String paymentId,
		String description,
		Instant createdAt) {
}
