package com.surepay.risk.repo;

import com.surepay.risk.domain.RiskRuleRow;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Per-merchant fraud rules (docs/PRODUCT.md FR-RISK.3). The four types and
 * their defaults are seeded lazily by {@link #ensureDefaults}, called before
 * every read, rather than at merchant registration — {@code identity} must
 * not depend on {@code risk} (docs/ARCHITECTURE.md section 2).
 */
@Repository
public class RiskRuleRepository {

	private static final String COLUMNS =
			"merchant_id, type, enabled, action, threshold_amount, threshold_count, window_seconds, "
					+ "created_at, updated_at";

	private final JdbcClient jdbc;

	public RiskRuleRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Amounts are in paise; windows in seconds (docs/PRODUCT.md FR-RISK.3 default table). */
	public void ensureDefaults(String merchantId) {
		insertDefault(merchantId, "amount_threshold", "flag", 10_000_000L, null, null);
		insertDefault(merchantId, "attempt_velocity", "flag", null, 10, 600);
		insertDefault(merchantId, "decline_velocity", "block", null, 5, 600);
		insertDefault(merchantId, "blocklist", "block", null, null, null);
	}

	private void insertDefault(String merchantId, String type, String action, Long thresholdAmount,
			Integer thresholdCount, Integer windowSeconds) {
		jdbc.sql("insert into risk_rules (merchant_id, type, action, threshold_amount, threshold_count, "
						+ "window_seconds) values (:merchantId, :type, :action, :thresholdAmount, :thresholdCount, "
						+ ":windowSeconds) on conflict (merchant_id, type) do nothing")
				.param("merchantId", merchantId).param("type", type).param("action", action)
				.param("thresholdAmount", thresholdAmount).param("thresholdCount", thresholdCount)
				.param("windowSeconds", windowSeconds)
				.update();
	}

	public List<RiskRuleRow> listForMerchant(String merchantId) {
		return jdbc.sql("select " + COLUMNS + " from risk_rules where merchant_id = :merchantId order by type")
				.param("merchantId", merchantId)
				.query(RiskRuleRow.class)
				.list();
	}

	public Optional<RiskRuleRow> find(String merchantId, String type) {
		return jdbc.sql("select " + COLUMNS + " from risk_rules where merchant_id = :merchantId and type = :type")
				.param("merchantId", merchantId).param("type", type)
				.query(RiskRuleRow.class)
				.optional();
	}

	public void update(String merchantId, String type, boolean enabled, String action, Long thresholdAmount,
			Integer thresholdCount, Integer windowSeconds) {
		jdbc.sql("update risk_rules set enabled = :enabled, action = :action, threshold_amount = :thresholdAmount, "
						+ "threshold_count = :thresholdCount, window_seconds = :windowSeconds, updated_at = now() "
						+ "where merchant_id = :merchantId and type = :type")
				.param("merchantId", merchantId).param("type", type).param("enabled", enabled)
				.param("action", action).param("thresholdAmount", thresholdAmount)
				.param("thresholdCount", thresholdCount).param("windowSeconds", windowSeconds)
				.update();
	}
}
