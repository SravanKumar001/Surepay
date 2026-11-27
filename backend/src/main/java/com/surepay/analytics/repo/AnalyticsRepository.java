package com.surepay.analytics.repo;

import com.surepay.analytics.AnalyticsDateRange;
import com.surepay.analytics.domain.AttemptTotalsRow;
import com.surepay.analytics.domain.DailyGrossRow;
import com.surepay.analytics.domain.DailyRefundRow;
import com.surepay.analytics.domain.GrossTotalsRow;
import com.surepay.analytics.domain.MethodTotalsRow;
import java.sql.Timestamp;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Read-only cross-table SQL (docs/ARCHITECTURE.md section 2: "analytics is
 * the one exception to table ownership"). Every query is scoped to one
 * merchant and a half-open UTC instant range built from Asia/Kolkata day
 * boundaries by {@link AnalyticsDateRange}.
 */
@Repository
public class AnalyticsRepository {

	private final JdbcClient jdbc;

	public AnalyticsRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Gross volume and successful-payment count, by when each payment succeeded. */
	public GrossTotalsRow grossTotals(String merchantId, AnalyticsDateRange range) {
		return bind(jdbc.sql("select count(*) as payment_count, coalesce(sum(amount), 0) as gross_volume "
				+ "from payments where merchant_id = :merchantId and status = 'succeeded' "
				+ "and succeeded_at >= :from and succeeded_at < :to"), merchantId, range)
				.query(GrossTotalsRow.class)
				.single();
	}

	/** Sum of refunds created in the range, independent of when the refunded payment succeeded. */
	public long refundVolume(String merchantId, AnalyticsDateRange range) {
		return bind(jdbc.sql("select coalesce(sum(amount), 0) from refunds "
				+ "where merchant_id = :merchantId and created_at >= :from and created_at < :to"), merchantId, range)
				.query(Long.class)
				.single();
	}

	/**
	 * Sum of the fee ledger's own entries in the range, not {@code payments.fee_amount}
	 * (docs/PRODUCT.md FR-ANL: "Sum of fee ledger entries") — this is what makes the
	 * figure reconcile with the ledger by construction (docs/ROADMAP.md 09.3).
	 */
	public long fees(String merchantId, AnalyticsDateRange range) {
		return bind(jdbc.sql("select coalesce(sum(e.amount), 0) from ledger_entries e "
				+ "join ledger_accounts a on a.id = e.account_id "
				+ "where a.merchant_id = :merchantId and a.code = 'platform_fee_revenue' and e.direction = 'credit' "
				+ "and e.created_at >= :from and e.created_at < :to"), merchantId, range)
				.query(Long.class)
				.single();
	}

	/** Attempts completed in the range, for the success rate. */
	public AttemptTotalsRow attemptTotals(String merchantId, AnalyticsDateRange range) {
		return bind(jdbc.sql("select count(*) filter (where status = 'succeeded') as succeeded_count, "
				+ "count(*) filter (where status = 'failed') as failed_count from payment_attempts "
				+ "where merchant_id = :merchantId and status in ('succeeded', 'failed') "
				+ "and completed_at >= :from and completed_at < :to"), merchantId, range)
				.query(AttemptTotalsRow.class)
				.single();
	}

	/** Succeeded payments in the range, split by the method of their one succeeded attempt. */
	public List<MethodTotalsRow> methodTotals(String merchantId, AnalyticsDateRange range) {
		return bind(jdbc.sql("select pa.method as method, count(*) as count, "
				+ "coalesce(sum(p.amount), 0) as gross_volume from payments p "
				+ "join payment_attempts pa on pa.payment_id = p.id and pa.status = 'succeeded' "
				+ "where p.merchant_id = :merchantId and p.status = 'succeeded' "
				+ "and p.succeeded_at >= :from and p.succeeded_at < :to group by pa.method order by pa.method"),
				merchantId, range)
				.query(MethodTotalsRow.class)
				.list();
	}

	/** Daily gross volume and successful-payment count, grouped by Asia/Kolkata day. */
	public List<DailyGrossRow> dailyGross(String merchantId, AnalyticsDateRange range) {
		return bind(jdbc.sql("select (succeeded_at at time zone 'Asia/Kolkata')::date as day, "
				+ "count(*) as payment_count, coalesce(sum(amount), 0) as gross_volume from payments "
				+ "where merchant_id = :merchantId and status = 'succeeded' "
				+ "and succeeded_at >= :from and succeeded_at < :to group by day"), merchantId, range)
				.query(DailyGrossRow.class)
				.list();
	}

	/** Daily refund volume, grouped by Asia/Kolkata day. */
	public List<DailyRefundRow> dailyRefunds(String merchantId, AnalyticsDateRange range) {
		return bind(jdbc.sql("select (created_at at time zone 'Asia/Kolkata')::date as day, "
				+ "coalesce(sum(amount), 0) as refund_volume from refunds "
				+ "where merchant_id = :merchantId and created_at >= :from and created_at < :to group by day"),
				merchantId, range)
				.query(DailyRefundRow.class)
				.list();
	}

	private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec spec, String merchantId,
			AnalyticsDateRange range) {
		return spec.param("merchantId", merchantId)
				.param("from", Timestamp.from(range.fromInstant()))
				.param("to", Timestamp.from(range.toExclusiveInstant()));
	}
}
