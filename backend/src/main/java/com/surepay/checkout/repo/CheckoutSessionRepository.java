package com.surepay.checkout.repo;

import com.surepay.checkout.domain.CheckoutSessionRow;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class CheckoutSessionRepository {

	private static final String COLUMNS = "id, merchant_id, payment_id, payment_link_id, success_url, cancel_url, "
			+ "status, expires_at, created_at, updated_at";

	private final JdbcClient jdbc;

	public CheckoutSessionRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String id, String merchantId, String paymentId, String paymentLinkId, String successUrl,
			String cancelUrl, Instant expiresAt) {
		jdbc.sql("insert into checkout_sessions (id, merchant_id, payment_id, payment_link_id, success_url, "
						+ "cancel_url, status, expires_at) values (:id, :merchantId, :paymentId, :paymentLinkId, "
						+ ":successUrl, :cancelUrl, 'open', :expiresAt)")
				.param("id", id).param("merchantId", merchantId).param("paymentId", paymentId)
				.param("paymentLinkId", paymentLinkId).param("successUrl", successUrl).param("cancelUrl", cancelUrl)
				.param("expiresAt", Timestamp.from(expiresAt))
				.update();
	}

	public Optional<CheckoutSessionRow> findById(String id) {
		return jdbc.sql("select " + COLUMNS + " from checkout_sessions where id = :id")
				.param("id", id)
				.query(CheckoutSessionRow.class)
				.optional();
	}

	public Optional<CheckoutSessionRow> findForMerchant(String merchantId, String id) {
		return jdbc.sql("select " + COLUMNS + " from checkout_sessions where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id)
				.query(CheckoutSessionRow.class)
				.optional();
	}

	public Optional<CheckoutSessionRow> findByPaymentId(String paymentId) {
		return jdbc.sql("select " + COLUMNS + " from checkout_sessions where payment_id = :paymentId")
				.param("paymentId", paymentId)
				.query(CheckoutSessionRow.class)
				.optional();
	}

	public void markCompleted(String id) {
		jdbc.sql("update checkout_sessions set status = 'completed', updated_at = now() "
						+ "where id = :id and status = 'open'")
				.param("id", id)
				.update();
	}

	public void markExpired(String id) {
		jdbc.sql("update checkout_sessions set status = 'expired', updated_at = now() "
						+ "where id = :id and status = 'open'")
				.param("id", id)
				.update();
	}

	/** Open sessions past their expiry, for the expiry job (docs/ARCHITECTURE.md section 6). */
	public List<CheckoutSessionRow> findExpiredOpenSessions(int limit) {
		return jdbc.sql("select " + COLUMNS + " from checkout_sessions "
						+ "where status = 'open' and expires_at <= now() order by expires_at limit :limit")
				.param("limit", limit)
				.query(CheckoutSessionRow.class)
				.list();
	}
}
