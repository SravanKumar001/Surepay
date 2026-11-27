package com.surepay.ledger.domain;

import java.time.Instant;

public record LedgerAccountRow(
		String id, String merchantId, String code, String type, String currency, Instant createdAt) {
}
