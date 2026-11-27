package com.surepay.identity.repo;

import com.surepay.identity.domain.RefreshTokenRow;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class RefreshTokenRepository {

	private final JdbcClient jdbc;

	public RefreshTokenRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(
			String id, String merchantId, String userId, String tokenHash, String familyId, Instant expiresAt,
			String userAgent, String ipAddress) {
		jdbc.sql("insert into refresh_tokens "
						+ "(id, merchant_id, user_id, token_hash, family_id, expires_at, user_agent, ip_address) "
						+ "values (:id, :merchantId, :userId, :tokenHash, :familyId, :expiresAt, :userAgent, :ipAddress)")
				.param("id", id)
				.param("merchantId", merchantId)
				.param("userId", userId)
				.param("tokenHash", tokenHash)
				.param("familyId", familyId)
				.param("expiresAt", Timestamp.from(expiresAt))
				.param("userAgent", userAgent)
				.param("ipAddress", ipAddress)
				.update();
	}

	public Optional<RefreshTokenRow> findByTokenHash(String tokenHash) {
		return jdbc.sql("select id, merchant_id, user_id, token_hash, family_id, expires_at, revoked_at, "
						+ "replaced_by_id from refresh_tokens where token_hash = :tokenHash")
				.param("tokenHash", tokenHash)
				.query(RefreshTokenRow.class)
				.optional();
	}

	/** Marks {@code id} revoked and records the token that replaced it (rotation). */
	public void revoke(String id, String replacedById) {
		jdbc.sql("update refresh_tokens set revoked_at = now(), replaced_by_id = :replacedById "
						+ "where id = :id and revoked_at is null")
				.param("id", id)
				.param("replacedById", replacedById)
				.update();
	}

	/** Revokes every still-usable token in the family (theft/reuse response). */
	public void revokeFamily(String familyId) {
		jdbc.sql("update refresh_tokens set revoked_at = now() where family_id = :familyId and revoked_at is null")
				.param("familyId", familyId)
				.update();
	}
}
