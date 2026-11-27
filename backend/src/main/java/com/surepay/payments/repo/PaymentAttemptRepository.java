package com.surepay.payments.repo;

import com.surepay.payments.domain.PaymentAttemptRow;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentAttemptRepository {

	private static final String COLUMNS = "id, merchant_id, payment_id, method, status, failure_code, "
			+ "card_brand, card_last4, card_exp_month, card_exp_year, upi_vpa, instrument_fingerprint, "
			+ "resolve_at, completed_at, created_at";

	private final JdbcClient jdbc;

	public PaymentAttemptRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** A card attempt resolves synchronously, so it is inserted with its final status directly. */
	public void insertCardAttempt(String id, String merchantId, String paymentId, String status,
			String failureCode, String brand, String last4, int expMonth, int expYear, String fingerprint) {
		jdbc.sql("insert into payment_attempts (id, merchant_id, payment_id, method, status, failure_code, "
						+ "card_brand, card_last4, card_exp_month, card_exp_year, instrument_fingerprint, "
						+ "completed_at) values (:id, :merchantId, :paymentId, 'card', :status, :failureCode, "
						+ ":brand, :last4, :expMonth, :expYear, :fingerprint, now())")
				.param("id", id).param("merchantId", merchantId).param("paymentId", paymentId)
				.param("status", status).param("failureCode", failureCode).param("brand", brand)
				.param("last4", last4).param("expMonth", expMonth).param("expYear", expYear)
				.param("fingerprint", fingerprint)
				.update();
	}

	/** A UPI attempt starts processing; the resolver job finishes it at or after {@code resolveAt}. */
	public void insertUpiAttempt(String id, String merchantId, String paymentId, String vpa, String fingerprint,
			Instant resolveAt) {
		jdbc.sql("insert into payment_attempts (id, merchant_id, payment_id, method, status, upi_vpa, "
						+ "instrument_fingerprint, resolve_at) values "
						+ "(:id, :merchantId, :paymentId, 'upi', 'processing', :vpa, :fingerprint, :resolveAt)")
				.param("id", id).param("merchantId", merchantId).param("paymentId", paymentId)
				.param("vpa", vpa).param("fingerprint", fingerprint).param("resolveAt", Timestamp.from(resolveAt))
				.update();
	}

	public Optional<PaymentAttemptRow> findById(String id) {
		return jdbc.sql("select " + COLUMNS + " from payment_attempts where id = :id")
				.param("id", id)
				.query(PaymentAttemptRow.class)
				.optional();
	}

	public List<PaymentAttemptRow> listForPayment(String merchantId, String paymentId) {
		return jdbc.sql("select " + COLUMNS + " from payment_attempts "
						+ "where merchant_id = :merchantId and payment_id = :paymentId order by created_at")
				.param("merchantId", merchantId).param("paymentId", paymentId)
				.query(PaymentAttemptRow.class)
				.list();
	}

	/** Due UPI attempts for the resolver job (docs/ARCHITECTURE.md section 6). */
	public List<String> findDueAttemptIds(int limit) {
		return jdbc.sql("select id from payment_attempts where status = 'processing' and resolve_at <= now() "
						+ "order by resolve_at limit :limit")
				.param("limit", limit)
				.query(String.class)
				.list();
	}

	public void markSucceeded(String id) {
		jdbc.sql("update payment_attempts set status = 'succeeded', completed_at = now() where id = :id")
				.param("id", id)
				.update();
	}

	public void markFailed(String id, String failureCode) {
		jdbc.sql("update payment_attempts set status = 'failed', failure_code = :failureCode, "
						+ "completed_at = now() where id = :id")
				.param("id", id).param("failureCode", failureCode)
				.update();
	}

	/** A UPI attempt the risk engine blocked outright never gets scheduled for the resolver. */
	public void insertBlockedUpiAttempt(String id, String merchantId, String paymentId, String vpa,
			String fingerprint) {
		jdbc.sql("insert into payment_attempts (id, merchant_id, payment_id, method, status, failure_code, "
						+ "upi_vpa, instrument_fingerprint, completed_at) values (:id, :merchantId, :paymentId, "
						+ "'upi', 'failed', 'blocked_by_risk', :vpa, :fingerprint, now())")
				.param("id", id).param("merchantId", merchantId).param("paymentId", paymentId).param("vpa", vpa)
				.param("fingerprint", fingerprint)
				.update();
	}

	/** Attempts on this instrument, any status, since a point in time (docs/PRODUCT.md FR-RISK.3). */
	public long countSince(String merchantId, String instrumentFingerprint, Instant since) {
		return jdbc.sql("select count(*) from payment_attempts where merchant_id = :merchantId "
						+ "and instrument_fingerprint = :fingerprint and created_at >= :since")
				.param("merchantId", merchantId).param("fingerprint", instrumentFingerprint)
				.param("since", Timestamp.from(since))
				.query(Long.class).single();
	}

	public long countFailedSince(String merchantId, String instrumentFingerprint, Instant since) {
		return jdbc.sql("select count(*) from payment_attempts where merchant_id = :merchantId "
						+ "and instrument_fingerprint = :fingerprint and status = 'failed' and created_at >= :since")
				.param("merchantId", merchantId).param("fingerprint", instrumentFingerprint)
				.param("since", Timestamp.from(since))
				.query(Long.class).single();
	}

	public Optional<String> findFingerprint(String merchantId, String id) {
		return jdbc.sql("select instrument_fingerprint from payment_attempts where merchant_id = :merchantId "
						+ "and id = :id")
				.param("merchantId", merchantId).param("id", id)
				.query(String.class)
				.optional();
	}
}
