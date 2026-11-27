package com.surepay.risk.repo;

import com.surepay.risk.domain.RiskBlocklistRow;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class RiskBlocklistRepository {

	private static final String COLUMNS = "id, merchant_id, kind, value, created_at";

	private final JdbcClient jdbc;

	public RiskBlocklistRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String id, String merchantId, String kind, String value) {
		jdbc.sql("insert into risk_blocklist (id, merchant_id, kind, value) "
						+ "values (:id, :merchantId, :kind, :value) on conflict (merchant_id, kind, value) do nothing")
				.param("id", id).param("merchantId", merchantId).param("kind", kind).param("value", value)
				.update();
	}

	public boolean contains(String merchantId, String kind, String value) {
		return jdbc.sql("select count(*) from risk_blocklist where merchant_id = :merchantId and kind = :kind "
						+ "and value = :value")
				.param("merchantId", merchantId).param("kind", kind).param("value", value)
				.query(Long.class).single() > 0;
	}

	public List<RiskBlocklistRow> listForMerchant(String merchantId) {
		return jdbc.sql("select " + COLUMNS + " from risk_blocklist where merchant_id = :merchantId "
						+ "order by created_at desc, id desc")
				.param("merchantId", merchantId)
				.query(RiskBlocklistRow.class)
				.list();
	}

	public Optional<RiskBlocklistRow> findForMerchant(String merchantId, String id) {
		return jdbc.sql("select " + COLUMNS + " from risk_blocklist where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id)
				.query(RiskBlocklistRow.class)
				.optional();
	}

	public void delete(String merchantId, String id) {
		jdbc.sql("delete from risk_blocklist where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id)
				.update();
	}
}
