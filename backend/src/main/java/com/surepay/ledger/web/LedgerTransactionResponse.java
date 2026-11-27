package com.surepay.ledger.web;

import java.time.Instant;
import java.util.List;

public record LedgerTransactionResponse(
		String id,
		String sourceType,
		String sourceId,
		String paymentId,
		String description,
		Instant createdAt,
		List<LedgerEntryResponse> entries) {
}
