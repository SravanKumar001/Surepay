package com.surepay.ledger.repo;

import com.surepay.ledger.domain.LedgerEntryRow;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class LedgerEntryRepository {

	private final JdbcClient jdbc;

	public LedgerEntryRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String merchantId, String transactionId, String accountId, String direction, long amount) {
		jdbc.sql("insert into ledger_entries (merchant_id, transaction_id, account_id, direction, amount, currency) "
						+ "values (:merchantId, :transactionId, :accountId, :direction, :amount, 'INR')")
				.param("merchantId", merchantId)
				.param("transactionId", transactionId)
				.param("accountId", accountId)
				.param("direction", direction)
				.param("amount", amount)
				.update();
	}

	public List<LedgerEntryRow> listForTransaction(String transactionId) {
		return jdbc.sql("select e.id, e.merchant_id, e.transaction_id, a.code as account_code, e.direction, "
						+ "e.amount, e.created_at from ledger_entries e "
						+ "join ledger_accounts a on a.id = e.account_id "
						+ "where e.transaction_id = :transactionId order by e.id")
				.param("transactionId", transactionId)
				.query(LedgerEntryRow.class)
				.list();
	}

	public int countForTransaction(String transactionId) {
		return jdbc.sql("select count(*) from ledger_entries where transaction_id = :transactionId")
				.param("transactionId", transactionId)
				.query(Integer.class)
				.single();
	}
}
