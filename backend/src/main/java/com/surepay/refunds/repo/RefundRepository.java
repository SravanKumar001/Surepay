package com.surepay.refunds.repo;

import com.surepay.refunds.domain.RefundRow;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class RefundRepository {

	private static final String COLUMNS = "id, merchant_id, payment_id, amount, reason, status, created_at";

	private final JdbcClient jdbc;

	public RefundRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String id, String merchantId, String paymentId, long amount, String reason) {
		jdbc.sql("insert into refunds (id, merchant_id, payment_id, amount, reason) "
						+ "values (:id, :merchantId, :paymentId, :amount, :reason)")
				.param("id", id).param("merchantId", merchantId).param("paymentId", paymentId)
				.param("amount", amount).param("reason", reason)
				.update();
	}

	public Optional<RefundRow> findForMerchant(String merchantId, String id) {
		return jdbc.sql("select " + COLUMNS + " from refunds where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id)
				.query(RefundRow.class)
				.optional();
	}

	/** Newest first, scoped to one merchant; an optional {@code paymentId} narrows to one payment's refunds. */
	public List<RefundRow> listForMerchant(String merchantId, String paymentId, String startingAfter, int limit) {
		StringBuilder sql = new StringBuilder("select " + COLUMNS + " from refunds where merchant_id = :merchantId");
		if (paymentId != null) {
			sql.append(" and payment_id = :paymentId");
		}
		if (startingAfter != null) {
			sql.append(" and (created_at, id) < (select created_at, id from refunds where id = :startingAfter)");
		}
		sql.append(" order by created_at desc, id desc limit :limit");

		var spec = jdbc.sql(sql.toString()).param("merchantId", merchantId).param("limit", limit);
		if (paymentId != null) {
			spec = spec.param("paymentId", paymentId);
		}
		if (startingAfter != null) {
			spec = spec.param("startingAfter", startingAfter);
		}
		return spec.query(RefundRow.class).list();
	}
}
