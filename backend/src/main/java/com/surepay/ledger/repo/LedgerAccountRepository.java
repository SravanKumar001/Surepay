package com.surepay.ledger.repo;

import com.surepay.ledger.AccountCode;
import com.surepay.shared.id.IdGenerator;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class LedgerAccountRepository {

	private final JdbcClient jdbc;

	public LedgerAccountRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Creates the account on first use and returns its id either way. */
	public String ensureAccountId(String merchantId, AccountCode code) {
		jdbc.sql("insert into ledger_accounts (id, merchant_id, code, type, currency) "
						+ "values (:id, :merchantId, :code, :type, 'INR') "
						+ "on conflict (merchant_id, code, currency) do nothing")
				.param("id", IdGenerator.next("lac"))
				.param("merchantId", merchantId)
				.param("code", code.code())
				.param("type", code.type())
				.update();
		return jdbc.sql("select id from ledger_accounts where merchant_id = :merchantId and code = :code "
						+ "and currency = 'INR'")
				.param("merchantId", merchantId)
				.param("code", code.code())
				.query(String.class)
				.single();
	}

	/** Credits minus debits; zero (not an error) for an account never posted to. */
	public long balance(String merchantId, AccountCode code) {
		return jdbc.sql("select coalesce(sum(case when e.direction = 'credit' then e.amount else -e.amount end), 0) "
						+ "from ledger_entries e join ledger_accounts a on a.id = e.account_id "
						+ "where a.merchant_id = :merchantId and a.code = :code")
				.param("merchantId", merchantId)
				.param("code", code.code())
				.query(Long.class)
				.single();
	}
}
