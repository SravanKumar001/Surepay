package com.surepay.webhooks.repo;

import com.surepay.webhooks.domain.WebhookDeliveryRow;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class WebhookDeliveryRepository {

	private static final String COLUMNS = "id, merchant_id, event_id, endpoint_id, status, attempt_count, "
			+ "next_attempt_at, locked_until, created_at, updated_at";

	private final JdbcClient jdbc;

	public WebhookDeliveryRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * One delivery per (event, endpoint); a re-publish of the same event is
	 * a no-op (docs/ARCHITECTURE.md section 5). {@code nextAttemptAt} comes
	 * from the caller's own {@link java.time.Clock}, not the database's, so
	 * it is never out of step with {@link #findDueIds}'s comparison.
	 */
	public void insert(String id, String merchantId, String eventId, String endpointId, Instant nextAttemptAt) {
		jdbc.sql("insert into webhook_deliveries (id, merchant_id, event_id, endpoint_id, next_attempt_at) "
						+ "values (:id, :merchantId, :eventId, :endpointId, :nextAttemptAt) "
						+ "on conflict (event_id, endpoint_id) do nothing")
				.param("id", id).param("merchantId", merchantId).param("eventId", eventId)
				.param("endpointId", endpointId).param("nextAttemptAt", Timestamp.from(nextAttemptAt))
				.update();
	}

	public Optional<WebhookDeliveryRow> findForMerchant(String merchantId, String id) {
		return jdbc.sql("select " + COLUMNS + " from webhook_deliveries where merchant_id = :merchantId "
						+ "and id = :id")
				.param("merchantId", merchantId).param("id", id)
				.query(WebhookDeliveryRow.class)
				.optional();
	}

	public Optional<WebhookDeliveryRow> findById(String id) {
		return jdbc.sql("select " + COLUMNS + " from webhook_deliveries where id = :id")
				.param("id", id)
				.query(WebhookDeliveryRow.class)
				.optional();
	}

	public List<WebhookDeliveryRow> listForMerchant(String merchantId, String eventId, String status,
			String startingAfter, int limit) {
		StringBuilder sql =
				new StringBuilder("select " + COLUMNS + " from webhook_deliveries where merchant_id = :merchantId");
		if (eventId != null) {
			sql.append(" and event_id = :eventId");
		}
		if (status != null) {
			sql.append(" and status = :status");
		}
		if (startingAfter != null) {
			sql.append(" and (created_at, id) < (select created_at, id from webhook_deliveries "
					+ "where id = :startingAfter)");
		}
		sql.append(" order by created_at desc, id desc limit :limit");

		JdbcClient.StatementSpec spec = jdbc.sql(sql.toString()).param("merchantId", merchantId).param("limit", limit);
		if (eventId != null) {
			spec = spec.param("eventId", eventId);
		}
		if (status != null) {
			spec = spec.param("status", status);
		}
		if (startingAfter != null) {
			spec = spec.param("startingAfter", startingAfter);
		}
		return spec.query(WebhookDeliveryRow.class).list();
	}

	/**
	 * Row-locks up to {@code limit} due deliveries ({@code SKIP LOCKED}, so
	 * two workers never claim the same one); the caller leases and commits
	 * before doing anything else (docs/ARCHITECTURE.md section 6 "Webhook
	 * delivery"). {@code now} comes from the worker's own {@link
	 * java.time.Clock} rather than the database's, so the retry schedule is
	 * testable with a controllable clock (docs/ROADMAP.md 08.3).
	 */
	public List<String> findDueIds(int limit, Instant now) {
		return jdbc.sql("select id from webhook_deliveries where status = 'pending' "
						+ "and next_attempt_at <= :now and (locked_until is null or locked_until < :now) "
						+ "order by next_attempt_at limit :limit for update skip locked")
				.param("now", Timestamp.from(now)).param("limit", limit)
				.query(String.class)
				.list();
	}

	public void lease(List<String> ids, Instant leaseUntil) {
		if (ids.isEmpty()) {
			return;
		}
		jdbc.sql("update webhook_deliveries set locked_until = :leaseUntil where id in (:ids)")
				.param("leaseUntil", Timestamp.from(leaseUntil)).param("ids", ids)
				.update();
	}

	public void markSucceeded(String id, int attemptCount) {
		jdbc.sql("update webhook_deliveries set status = 'succeeded', attempt_count = :attemptCount, "
						+ "locked_until = null, updated_at = now() where id = :id")
				.param("id", id).param("attemptCount", attemptCount)
				.update();
	}

	public void markFailedAttempt(String id, int attemptCount, Instant nextAttemptAt) {
		jdbc.sql("update webhook_deliveries set attempt_count = :attemptCount, next_attempt_at = :nextAttemptAt, "
						+ "locked_until = null, updated_at = now() where id = :id")
				.param("id", id).param("attemptCount", attemptCount)
				.param("nextAttemptAt", Timestamp.from(nextAttemptAt))
				.update();
	}

	public void markFinalFailure(String id, int attemptCount) {
		jdbc.sql("update webhook_deliveries set status = 'failed', attempt_count = :attemptCount, "
						+ "locked_until = null, updated_at = now() where id = :id")
				.param("id", id).param("attemptCount", attemptCount)
				.update();
	}

	/** Manual resend (docs/ARCHITECTURE.md section 7): a fresh six-attempt cycle, due immediately. */
	public boolean resend(String merchantId, String id, Instant now) {
		int rows = jdbc.sql("update webhook_deliveries set status = 'pending', attempt_count = 0, "
						+ "next_attempt_at = :now, locked_until = null, updated_at = now() "
						+ "where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id).param("now", Timestamp.from(now))
				.update();
		return rows == 1;
	}
}
