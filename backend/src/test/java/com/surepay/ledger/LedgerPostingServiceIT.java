package com.surepay.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.surepay.TestcontainersConfiguration;
import com.surepay.shared.id.IdGenerator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Exercises the ledger's own database guarantees directly (docs/ROADMAP.md
 * 03.1, 03.2, 03.3, 03.4, 03.6). ledger_transactions.payment_id has carried
 * a real foreign key since Phase 04, so every payment id used here is first
 * inserted as a minimal real row.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class LedgerPostingServiceIT {

	@Autowired
	private LedgerPostingService postingService;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private PlatformTransactionManager transactionManager;

	private String merchantId(String suffix) {
		String id = IdGenerator.next("mer");
		jdbc.sql("insert into merchants (id, name) values (:id, :name)")
				.param("id", id)
				.param("name", "Ledger Test Merchant " + suffix)
				.update();
		return id;
	}

	private String paymentId(String merchantId, long amount) {
		String id = IdGenerator.next("pay");
		jdbc.sql("insert into payments (id, merchant_id, amount, currency, status) "
						+ "values (:id, :merchantId, :amount, 'INR', 'requires_payment_method')")
				.param("id", id).param("merchantId", merchantId).param("amount", amount)
				.update();
		return id;
	}

	private int countEntries(String transactionId) {
		return jdbc.sql("select count(*) from ledger_entries where transaction_id = :id")
				.param("id", transactionId)
				.query(Integer.class)
				.single();
	}

	@Test
	void postingTheSameSourceTwiceCreatesOneTransaction() {
		String merchantId = merchantId("A");
		String paymentId = paymentId(merchantId, 10_000);

		var first = postingService.post(merchantId, SourceType.PAYMENT, paymentId, paymentId, 10_000, 200, "first");
		var second = postingService.post(merchantId, SourceType.PAYMENT, paymentId, paymentId, 10_000, 200, "second");

		assertThat(second.id()).isEqualTo(first.id());
		int rows = jdbc.sql("select count(*) from ledger_transactions where source_type = 'payment' "
						+ "and source_id = :id")
				.param("id", paymentId)
				.query(Integer.class)
				.single();
		assertThat(rows).isEqualTo(1);
	}

	@Test
	void zeroFeeOmitsTheFeeEntry() {
		String merchantId = merchantId("B");
		String paymentId = paymentId(merchantId, 5_000);

		var transaction = postingService.post(merchantId, SourceType.PAYMENT, paymentId, paymentId, 5_000, 0, null);

		assertThat(countEntries(transaction.id())).isEqualTo(2);
	}

	@Test
	void nonZeroFeePostsThreeEntries() {
		String merchantId = merchantId("C");
		String paymentId = paymentId(merchantId, 5_000);

		var transaction = postingService.post(merchantId, SourceType.PAYMENT, paymentId, paymentId, 5_000, 100, null);

		assertThat(countEntries(transaction.id())).isEqualTo(3);
	}

	@Test
	void unbalancedTransactionIsRejectedByTheDatabase() {
		String merchantId = merchantId("D");
		String txId = IdGenerator.next("ltx");
		String paymentId = paymentId(merchantId, 1_000);
		String accountId = ensureClearingAccount(merchantId);

		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		assertThatThrownBy(() -> tx.execute(status -> {
			jdbc.sql("insert into ledger_transactions (id, merchant_id, source_type, source_id, payment_id) "
							+ "values (:id, :merchantId, 'payment', :paymentId, :paymentId)")
					.param("id", txId).param("merchantId", merchantId).param("paymentId", paymentId)
					.update();
			jdbc.sql("insert into ledger_entries (merchant_id, transaction_id, account_id, direction, amount, "
							+ "currency) values (:merchantId, :txId, :accountId, 'debit', 100, 'INR')")
					.param("merchantId", merchantId).param("txId", txId).param("accountId", accountId)
					.update();
			jdbc.sql("insert into ledger_entries (merchant_id, transaction_id, account_id, direction, amount, "
							+ "currency) values (:merchantId, :txId, :accountId, 'credit', 99, 'INR')")
					.param("merchantId", merchantId).param("txId", txId).param("accountId", accountId)
					.update();
			return null;
		}))
				// The deferred trigger fires at commit, which Spring reports as a
				// TransactionSystemException rather than translating it like a
				// statement-level DataAccessException; either way the database rejected it.
				.isInstanceOfAny(DataAccessException.class, TransactionSystemException.class);

		assertThat(countTransactionRows(txId)).isZero();
		assertThat(countEntries(txId)).isZero();
	}

	@Test
	void singleEntryTransactionIsRejectedByTheDatabase() {
		String merchantId = merchantId("E");
		String txId = IdGenerator.next("ltx");
		String paymentId = paymentId(merchantId, 1_000);
		String accountId = ensureClearingAccount(merchantId);

		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		assertThatThrownBy(() -> tx.execute(status -> {
			jdbc.sql("insert into ledger_transactions (id, merchant_id, source_type, source_id, payment_id) "
							+ "values (:id, :merchantId, 'payment', :paymentId, :paymentId)")
					.param("id", txId).param("merchantId", merchantId).param("paymentId", paymentId)
					.update();
			jdbc.sql("insert into ledger_entries (merchant_id, transaction_id, account_id, direction, amount, "
							+ "currency) values (:merchantId, :txId, :accountId, 'debit', 100, 'INR')")
					.param("merchantId", merchantId).param("txId", txId).param("accountId", accountId)
					.update();
			return null;
		})).isInstanceOfAny(DataAccessException.class, TransactionSystemException.class);

		assertThat(countTransactionRows(txId)).isZero();
	}

	@Test
	void updateDeleteAndTruncateAreRejectedOnBothTables() {
		String merchantId = merchantId("F");
		String paymentId = paymentId(merchantId, 1_000);
		var transaction = postingService.post(merchantId, SourceType.PAYMENT, paymentId, paymentId, 1_000, 0, null);

		assertThatThrownBy(() -> jdbc.sql("update ledger_transactions set description = 'x' where id = :id")
				.param("id", transaction.id()).update()).isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> jdbc.sql("delete from ledger_transactions where id = :id")
				.param("id", transaction.id()).update()).isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> jdbc.sql("truncate ledger_transactions").update())
				.isInstanceOf(DataAccessException.class);

		assertThatThrownBy(() -> jdbc.sql("update ledger_entries set amount = 1 where transaction_id = :id")
				.param("id", transaction.id()).update()).isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> jdbc.sql("delete from ledger_entries where transaction_id = :id")
				.param("id", transaction.id()).update()).isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> jdbc.sql("truncate ledger_entries").update())
				.isInstanceOf(DataAccessException.class);
	}

	private String ensureClearingAccount(String merchantId) {
		String id = IdGenerator.next("lac");
		jdbc.sql("insert into ledger_accounts (id, merchant_id, code, type, currency) "
						+ "values (:id, :merchantId, 'processor_clearing', 'asset', 'INR')")
				.param("id", id).param("merchantId", merchantId)
				.update();
		return id;
	}

	private int countTransactionRows(String id) {
		return jdbc.sql("select count(*) from ledger_transactions where id = :id")
				.param("id", id)
				.query(Integer.class)
				.single();
	}
}
