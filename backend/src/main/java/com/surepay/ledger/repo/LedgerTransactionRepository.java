package com.surepay.ledger.repo;

import com.surepay.ledger.domain.LedgerTransactionRow;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class LedgerTransactionRepository {

	private final JdbcClient jdbc;

	public LedgerTransactionRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** True if this call posted the transaction; false if {@code (sourceType, sourceId)} was already posted. */
	public boolean tryInsert(String id, String merchantId, String sourceType, String sourceId, String paymentId,
			String description) {
		int rows = jdbc.sql("insert into ledger_transactions (id, merchant_id, source_type, source_id, payment_id, "
						+ "description) values (:id, :merchantId, :sourceType, :sourceId, :paymentId, :description) "
						+ "on conflict (source_type, source_id) do nothing")
				.param("id", id)
				.param("merchantId", merchantId)
				.param("sourceType", sourceType)
				.param("sourceId", sourceId)
				.param("paymentId", paymentId)
				.param("description", description)
				.update();
		return rows == 1;
	}

	public Optional<LedgerTransactionRow> findBySource(String sourceType, String sourceId) {
		return jdbc.sql("select id, merchant_id, source_type, source_id, payment_id, description, created_at "
						+ "from ledger_transactions where source_type = :sourceType and source_id = :sourceId")
				.param("sourceType", sourceType)
				.param("sourceId", sourceId)
				.query(LedgerTransactionRow.class)
				.optional();
	}

	/** Newest first, scoped to one merchant; an optional {@code paymentId} includes that payment's refunds too. */
	public List<LedgerTransactionRow> listForMerchant(String merchantId, String paymentId, String startingAfter,
			int limit) {
		StringBuilder sql = new StringBuilder(
				"select id, merchant_id, source_type, source_id, payment_id, description, created_at "
						+ "from ledger_transactions where merchant_id = :merchantId");
		if (paymentId != null) {
			sql.append(" and payment_id = :paymentId");
		}
		if (startingAfter != null) {
			sql.append(" and (created_at, id) < (select created_at, id from ledger_transactions "
					+ "where id = :startingAfter)");
		}
		sql.append(" order by created_at desc, id desc limit :limit");

		var spec = jdbc.sql(sql.toString()).param("merchantId", merchantId).param("limit", limit);
		if (paymentId != null) {
			spec = spec.param("paymentId", paymentId);
		}
		if (startingAfter != null) {
			spec = spec.param("startingAfter", startingAfter);
		}
		return spec.query(LedgerTransactionRow.class).list();
	}
}
