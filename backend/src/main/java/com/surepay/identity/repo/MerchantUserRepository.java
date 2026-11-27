package com.surepay.identity.repo;

import com.surepay.identity.domain.MerchantUserRow;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class MerchantUserRepository {

	private final JdbcClient jdbc;

	public MerchantUserRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String id, String merchantId, String email, String passwordHash, String role) {
		jdbc.sql("insert into merchant_users (id, merchant_id, email, password_hash, role) "
						+ "values (:id, :merchantId, :email, :passwordHash, :role)")
				.param("id", id)
				.param("merchantId", merchantId)
				.param("email", email)
				.param("passwordHash", passwordHash)
				.param("role", role)
				.update();
	}

	public Optional<MerchantUserRow> findByEmail(String email) {
		return jdbc.sql("select id, merchant_id, email, password_hash, role, created_at "
						+ "from merchant_users where email_lower = lower(:email)")
				.param("email", email)
				.query(MerchantUserRow.class)
				.optional();
	}

	/** One row per merchant (docs/PRODUCT.md FR-AUTH.4) — the user an API key authenticates as. */
	public Optional<MerchantUserRow> findByMerchantId(String merchantId) {
		return jdbc.sql("select id, merchant_id, email, password_hash, role, created_at "
						+ "from merchant_users where merchant_id = :merchantId")
				.param("merchantId", merchantId)
				.query(MerchantUserRow.class)
				.optional();
	}

	public Optional<MerchantUserRow> findById(String id) {
		return jdbc.sql("select id, merchant_id, email, password_hash, role, created_at "
						+ "from merchant_users where id = :id")
				.param("id", id)
				.query(MerchantUserRow.class)
				.optional();
	}

	public boolean existsByEmail(String email) {
		return jdbc.sql("select count(*) from merchant_users where email_lower = lower(:email)")
				.param("email", email)
				.query(Integer.class)
				.single() > 0;
	}
}
