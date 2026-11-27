package com.surepay.shared.idempotency;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class IdempotencyRepository {

	private final JdbcClient jdbc;

	public IdempotencyRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** A bounded wait for a concurrent holder of the same key, scoped to this transaction only. */
	public void setLockTimeout(Duration timeout) {
		jdbc.sql("set local lock_timeout = '" + timeout.toMillis() + "ms'").update();
	}

	/** True if this call created the row; false if one already existed (a concurrent duplicate). */
	public boolean tryInsert(String merchantId, String scope, String key, String requestHash, Instant expiresAt) {
		int rows = jdbc.sql("insert into idempotency_keys (merchant_id, scope, key, request_hash, expires_at) "
						+ "values (:merchantId, :scope, :key, :requestHash, :expiresAt) "
						+ "on conflict (merchant_id, scope, key) do nothing")
				.param("merchantId", merchantId)
				.param("scope", scope)
				.param("key", key)
				.param("requestHash", requestHash)
				.param("expiresAt", Timestamp.from(expiresAt))
				.update();
		return rows == 1;
	}

	public Optional<IdempotencyKeyRow> find(String merchantId, String scope, String key) {
		return jdbc.sql("select merchant_id, scope, key, request_hash, response_status, "
						+ "response_body::text as response_body_json, expires_at, created_at from idempotency_keys "
						+ "where merchant_id = :merchantId and scope = :scope and key = :key")
				.param("merchantId", merchantId)
				.param("scope", scope)
				.param("key", key)
				.query(IdempotencyKeyRow.class)
				.optional();
	}

	public void storeResponse(String merchantId, String scope, String key, int status, String bodyJson) {
		jdbc.sql("update idempotency_keys set response_status = :status, response_body = cast(:body as jsonb) "
						+ "where merchant_id = :merchantId and scope = :scope and key = :key")
				.param("status", status)
				.param("body", bodyJson)
				.param("merchantId", merchantId)
				.param("scope", scope)
				.param("key", key)
				.update();
	}
}
