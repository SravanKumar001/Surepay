package com.surepay.ledger.web;

import com.surepay.ledger.AccountCode;
import com.surepay.ledger.domain.LedgerTransactionRow;
import com.surepay.ledger.repo.LedgerAccountRepository;
import com.surepay.ledger.repo.LedgerEntryRepository;
import com.surepay.ledger.repo.LedgerTransactionRepository;
import com.surepay.shared.context.MerchantContext;
import com.surepay.shared.context.MerchantPrincipal;
import com.surepay.shared.web.ListResponse;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** A merchant's own balance and ledger history (docs/PRODUCT.md FR-LED.2) — never another merchant's. */
@RestController
public class LedgerController {

	private final LedgerAccountRepository accounts;
	private final LedgerTransactionRepository transactions;
	private final LedgerEntryRepository entries;

	public LedgerController(LedgerAccountRepository accounts, LedgerTransactionRepository transactions,
			LedgerEntryRepository entries) {
		this.accounts = accounts;
		this.transactions = transactions;
		this.entries = entries;
	}

	@GetMapping("/v1/balance")
	public BalanceResponse balance() {
		MerchantPrincipal principal = MerchantContext.require();
		return new BalanceResponse("INR", accounts.balance(principal.merchantId(), AccountCode.MERCHANT_PAYABLE));
	}

	@GetMapping("/v1/ledger/transactions")
	public ListResponse<LedgerTransactionResponse> list(
			@RequestParam(defaultValue = "20") int limit,
			@RequestParam(name = "starting_after", required = false) String startingAfter,
			@RequestParam(name = "payment_id", required = false) String paymentId) {
		MerchantPrincipal principal = MerchantContext.require();
		int pageSize = Math.min(Math.max(limit, 1), 100);
		List<LedgerTransactionRow> rows =
				transactions.listForMerchant(principal.merchantId(), paymentId, startingAfter, pageSize + 1);
		boolean hasMore = rows.size() > pageSize;
		var page = (hasMore ? rows.subList(0, pageSize) : rows).stream().map(this::toResponse).toList();
		return new ListResponse<>(page, hasMore);
	}

	private LedgerTransactionResponse toResponse(LedgerTransactionRow row) {
		var entryResponses = entries.listForTransaction(row.id()).stream()
				.map(e -> new LedgerEntryResponse(e.accountCode(), e.direction(), e.amount()))
				.toList();
		return new LedgerTransactionResponse(row.id(), row.sourceType(), row.sourceId(), row.paymentId(),
				row.description(), row.createdAt(), entryResponses);
	}
}
