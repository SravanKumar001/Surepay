package com.surepay.identity.repo;

import com.surepay.identity.domain.ApiKeyRow;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ApiKeyRepository {

	private final JdbcClient jdbc;

	public ApiKeyRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String id, String merchantId, String name, String secretHash, String prefix, String last4) {
		jdbc.sql("insert into api_keys (id, merchant_id, name, secret_hash, prefix, last4) "
						+ "values (:id, :merchantId, :name, :secretHash, :prefix, :last4)")
				.param("id", id).param("merchantId", merchantId).param("name", name)
				.param("secretHash", secretHash).param("prefix", prefix).param("last4", last4)
				.update();
	}

	/** Only an unrevoked key authenticates (docs/ROADMAP.md 04.8: a revoked key gets 401). */
	public Optional<ApiKeyRow> findActiveBySecretHash(String secretHash) {
		return jdbc.sql("select id, merchant_id, name, secret_hash, prefix, last4, last_used_at, revoked_at, "
						+ "created_at from api_keys where secret_hash = :secretHash and revoked_at is null")
				.param("secretHash", secretHash)
				.query(ApiKeyRow.class)
				.optional();
	}

	public List<ApiKeyRow> listForMerchant(String merchantId) {
		return jdbc.sql("select id, merchant_id, name, secret_hash, prefix, last4, last_used_at, revoked_at, "
						+ "created_at from api_keys where merchant_id = :merchantId order by created_at desc")
				.param("merchantId", merchantId)
				.query(ApiKeyRow.class)
				.list();
	}

	public void touchLastUsed(String id) {
		jdbc.sql("update api_keys set last_used_at = now() where id = :id").param("id", id).update();
	}

	/** Scoped to the owning merchant: another merchant's key id simply matches no row (docs/ROADMAP.md 04.8). */
	public boolean revoke(String merchantId, String id) {
		int rows = jdbc.sql("update api_keys set revoked_at = now() "
						+ "where id = :id and merchant_id = :merchantId and revoked_at is null")
				.param("id", id).param("merchantId", merchantId)
				.update();
		return rows == 1;
	}
}
