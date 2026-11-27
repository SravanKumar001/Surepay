package com.surepay.ledger.domain;

import java.time.Instant;

/** {@code accountCode} is joined in from {@code ledger_accounts}, not the raw account id. */
public record LedgerEntryRow(
		Long id, String merchantId, String transactionId, String accountCode, String direction, Long amount,
		Instant createdAt) {
}
