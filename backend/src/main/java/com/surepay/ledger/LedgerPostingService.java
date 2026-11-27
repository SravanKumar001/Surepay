package com.surepay.ledger;

import com.surepay.ledger.domain.LedgerTransactionRow;
import com.surepay.ledger.repo.LedgerAccountRepository;
import com.surepay.ledger.repo.LedgerEntryRepository;
import com.surepay.ledger.repo.LedgerTransactionRepository;
import com.surepay.shared.id.IdGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Posts one balanced transaction per payment or refund (docs/ARCHITECTURE.md
 * section 5 "ledger"). Posting the same {@code sourceType}/{@code sourceId}
 * twice is a no-op that returns the transaction posted the first time
 * (docs/ROADMAP.md 03.3) — the database's own unique constraint is the
 * source of truth for that, not an in-memory check.
 */
@Service
public class LedgerPostingService {

	private final LedgerAccountRepository accounts;
	private final LedgerTransactionRepository transactions;
	private final LedgerEntryRepository entries;

	public LedgerPostingService(LedgerAccountRepository accounts, LedgerTransactionRepository transactions,
			LedgerEntryRepository entries) {
		this.accounts = accounts;
		this.transactions = transactions;
		this.entries = entries;
	}

	@Transactional
	public LedgerTransactionRow post(String merchantId, SourceType sourceType, String sourceId, String paymentId,
			long amount, long feeAmount, String description) {
		if (amount <= 0) {
			throw new IllegalArgumentException("amount must be positive");
		}
		if (feeAmount < 0 || feeAmount > amount) {
			throw new IllegalArgumentException("feeAmount must be between 0 and amount");
		}
		if (sourceType == SourceType.REFUND && feeAmount != 0) {
			throw new IllegalArgumentException("refunds never carry a fee (docs/PRODUCT.md FR-REF.3)");
		}

		String transactionId = IdGenerator.next("ltx");
		boolean inserted = transactions.tryInsert(transactionId, merchantId, sourceType.value(), sourceId, paymentId,
				description);
		if (!inserted) {
			return transactions.findBySource(sourceType.value(), sourceId)
					.orElseThrow(() -> new IllegalStateException("ledger transaction vanished for " + sourceId));
		}

		String clearingAccountId = accounts.ensureAccountId(merchantId, AccountCode.PROCESSOR_CLEARING);
		String payableAccountId = accounts.ensureAccountId(merchantId, AccountCode.MERCHANT_PAYABLE);

		if (sourceType == SourceType.PAYMENT) {
			entries.insert(merchantId, transactionId, clearingAccountId, "debit", amount);
			entries.insert(merchantId, transactionId, payableAccountId, "credit", amount - feeAmount);
			if (feeAmount > 0) {
				String feeAccountId = accounts.ensureAccountId(merchantId, AccountCode.PLATFORM_FEE_REVENUE);
				entries.insert(merchantId, transactionId, feeAccountId, "credit", feeAmount);
			}
		} else {
			entries.insert(merchantId, transactionId, clearingAccountId, "credit", amount);
			entries.insert(merchantId, transactionId, payableAccountId, "debit", amount);
		}

		return transactions.findBySource(sourceType.value(), sourceId).orElseThrow();
	}
}
