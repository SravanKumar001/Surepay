package com.surepay.identity.repo;

import com.surepay.identity.domain.MerchantRow;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class MerchantRepository {

	private final JdbcClient jdbc;

	public MerchantRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String id, String name) {
		jdbc.sql("insert into merchants (id, name) values (:id, :name)")
				.param("id", id)
				.param("name", name)
				.update();
	}

	public Optional<MerchantRow> findById(String id) {
		return jdbc.sql(
						"select id, name, card_fee_bps, upi_fee_bps, created_at from merchants where id = :id")
				.param("id", id)
				.query(MerchantRow.class)
				.optional();
	}

	public void updateProfile(String id, String name, int cardFeeBps, int upiFeeBps) {
		jdbc.sql("update merchants set name = :name, card_fee_bps = :cardFeeBps, upi_fee_bps = :upiFeeBps "
						+ "where id = :id")
				.param("name", name)
				.param("cardFeeBps", cardFeeBps)
				.param("upiFeeBps", upiFeeBps)
				.param("id", id)
				.update();
	}

	/** Just the fee rates — the narrowest view {@code payments} needs to compute a succeeded payment's fee. */
	public record FeeRates(int cardFeeBps, int upiFeeBps) {
	}

	public Optional<FeeRates> findFeeRates(String id) {
		return jdbc.sql("select card_fee_bps, upi_fee_bps from merchants where id = :id")
				.param("id", id)
				.query(FeeRates.class)
				.optional();
	}

	/** Just the business name — the narrowest view a payer-facing page needs (docs/PRODUCT.md FR-CHK.2). */
	public Optional<String> findName(String id) {
		return jdbc.sql("select name from merchants where id = :id")
				.param("id", id)
				.query(String.class)
				.optional();
	}
}
