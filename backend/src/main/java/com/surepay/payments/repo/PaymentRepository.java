package com.surepay.payments.repo;

import com.surepay.payments.domain.PaymentRow;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentRepository {

	private static final String COLUMNS = "id, merchant_id, amount, currency, status, source, description, "
			+ "customer_email, metadata::text as metadata_json, amount_refunded, fee_amount, succeeded_at, "
			+ "canceled_at, created_at, updated_at";

	private final JdbcClient jdbc;

	public PaymentRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String id, String merchantId, long amount, String description, String customerEmail,
			String metadataJson, String source) {
		jdbc.sql("insert into payments (id, merchant_id, amount, currency, status, source, description, "
						+ "customer_email, metadata) values (:id, :merchantId, :amount, 'INR', "
						+ "'requires_payment_method', :source, :description, :customerEmail, "
						+ "cast(:metadata as jsonb))")
				.param("id", id).param("merchantId", merchantId).param("amount", amount)
				.param("source", source).param("description", description).param("customerEmail", customerEmail)
				.param("metadata", metadataJson)
				.update();
	}

	public Optional<PaymentRow> findForMerchant(String merchantId, String id) {
		return jdbc.sql("select " + COLUMNS + " from payments where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id)
				.query(PaymentRow.class)
				.optional();
	}

	/** Serializes concurrent confirms/cancels on the same payment (docs/ROADMAP.md 04.3). */
	public Optional<PaymentRow> lockForMerchant(String merchantId, String id) {
		return jdbc.sql("select " + COLUMNS + " from payments where merchant_id = :merchantId and id = :id "
						+ "for update")
				.param("merchantId", merchantId).param("id", id)
				.query(PaymentRow.class)
				.optional();
	}

	/** Used only by the UPI resolver, which already knows the payment's merchant from the attempt row. */
	public Optional<PaymentRow> lockById(String merchantId, String id) {
		return lockForMerchant(merchantId, id);
	}

	public void markProcessing(String merchantId, String id) {
		jdbc.sql("update payments set status = 'processing', updated_at = now() "
						+ "where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id)
				.update();
	}

	public void markSucceeded(String merchantId, String id, long feeAmount) {
		jdbc.sql("update payments set status = 'succeeded', fee_amount = :feeAmount, succeeded_at = now(), "
						+ "updated_at = now() where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id).param("feeAmount", feeAmount)
				.update();
	}

	/** A failed attempt leaves the payment open for another one (docs/PRODUCT.md FR-PAY.4). */
	public void reopen(String merchantId, String id) {
		jdbc.sql("update payments set status = 'requires_payment_method', updated_at = now() "
						+ "where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id)
				.update();
	}

	public void cancel(String merchantId, String id) {
		jdbc.sql("update payments set status = 'canceled', canceled_at = now(), updated_at = now() "
						+ "where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id)
				.update();
	}

	/** Raises {@code amount_refunded}; the database rejects a value outside 0..amount. */
	public void markRefunded(String merchantId, String id, long amountRefunded) {
		jdbc.sql("update payments set amount_refunded = :amountRefunded, updated_at = now() "
						+ "where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id).param("amountRefunded", amountRefunded)
				.update();
	}

	/** Newest first, scoped to one merchant; one row over {@code limit} tells the caller there's more. */
	public List<PaymentRow> listForMerchant(String merchantId, PaymentFilters filters, String startingAfter,
			int limit) {
		StringBuilder sql = new StringBuilder("select " + COLUMNS + " from payments p "
				+ "where p.merchant_id = :merchantId");
		appendFilters(sql, filters);
		if (startingAfter != null) {
			sql.append(" and (p.created_at, p.id) < (select created_at, id from payments where id = :startingAfter)");
		}
		sql.append(" order by p.created_at desc, p.id desc limit :limit");

		var spec = jdbc.sql(sql.toString()).param("merchantId", merchantId).param("limit", limit);
		spec = bindFilters(spec, filters);
		if (startingAfter != null) {
			spec = spec.param("startingAfter", startingAfter);
		}
		return spec.query(PaymentRow.class).list();
	}

	/** Same filters as the list, no pagination, newest first; capped so an export can't exhaust memory. */
	public List<PaymentRow> exportForMerchant(String merchantId, PaymentFilters filters) {
		StringBuilder sql = new StringBuilder("select " + COLUMNS + " from payments p "
				+ "where p.merchant_id = :merchantId");
		appendFilters(sql, filters);
		sql.append(" order by p.created_at desc, p.id desc limit 10000");

		var spec = jdbc.sql(sql.toString()).param("merchantId", merchantId);
		spec = bindFilters(spec, filters);
		return spec.query(PaymentRow.class).list();
	}

	private static void appendFilters(StringBuilder sql, PaymentFilters f) {
		if (f.status() != null) {
			sql.append(" and p.status = :status");
		}
		if (f.method() != null) {
			sql.append(" and exists (select 1 from payment_attempts pa where pa.payment_id = p.id "
					+ "and pa.method = :method)");
		}
		if (f.createdGte() != null) {
			sql.append(" and p.created_at >= :createdGte");
		}
		if (f.createdLte() != null) {
			sql.append(" and p.created_at <= :createdLte");
		}
		if (f.amountGte() != null) {
			sql.append(" and p.amount >= :amountGte");
		}
		if (f.amountLte() != null) {
			sql.append(" and p.amount <= :amountLte");
		}
		if (f.q() != null) {
			sql.append(" and (p.id = :q or lower(p.customer_email) like lower(:qLike))");
		}
	}

	private static JdbcClient.StatementSpec bindFilters(JdbcClient.StatementSpec spec, PaymentFilters f) {
		if (f.status() != null) {
			spec = spec.param("status", f.status());
		}
		if (f.method() != null) {
			spec = spec.param("method", f.method());
		}
		if (f.createdGte() != null) {
			spec = spec.param("createdGte", Timestamp.from(f.createdGte()));
		}
		if (f.createdLte() != null) {
			spec = spec.param("createdLte", Timestamp.from(f.createdLte()));
		}
		if (f.amountGte() != null) {
			spec = spec.param("amountGte", f.amountGte());
		}
		if (f.amountLte() != null) {
			spec = spec.param("amountLte", f.amountLte());
		}
		if (f.q() != null) {
			spec = spec.param("q", f.q()).param("qLike", "%" + f.q() + "%");
		}
		return spec;
	}

	/** docs/ROADMAP.md 04.7: balance equals the sum of succeeded payments minus fees. */
	public long sumSucceededNet(String merchantId) {
		return jdbc.sql("select coalesce(sum(amount - fee_amount), 0) from payments "
						+ "where merchant_id = :merchantId and status = 'succeeded'")
				.param("merchantId", merchantId)
				.query(Long.class)
				.single();
	}
}
