package com.surepay.risk.repo;

import com.surepay.risk.domain.RiskAssessmentRow;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class RiskAssessmentRepository {

	private static final String COLUMNS = "id, merchant_id, attempt_id, payment_id, instrument_fingerprint, "
			+ "outcome, matched_rules::text as matched_rules_json, review_status, reviewed_at, reviewed_by, "
			+ "created_at";

	private final JdbcClient jdbc;

	public RiskAssessmentRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String id, String merchantId, String attemptId, String paymentId, String fingerprint,
			String outcome, String matchedRulesJson, String reviewStatus) {
		jdbc.sql("insert into risk_assessments (id, merchant_id, attempt_id, payment_id, instrument_fingerprint, "
						+ "outcome, matched_rules, review_status) values (:id, :merchantId, :attemptId, :paymentId, "
						+ ":fingerprint, :outcome, cast(:matchedRules as jsonb), :reviewStatus)")
				.param("id", id).param("merchantId", merchantId).param("attemptId", attemptId)
				.param("paymentId", paymentId).param("fingerprint", fingerprint).param("outcome", outcome)
				.param("matchedRules", matchedRulesJson).param("reviewStatus", reviewStatus)
				.update();
	}

	public Optional<RiskAssessmentRow> findForMerchant(String merchantId, String id) {
		return jdbc.sql("select " + COLUMNS + " from risk_assessments where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id)
				.query(RiskAssessmentRow.class)
				.optional();
	}

	/** Newest first, scoped to one merchant; cursor pagination plus optional filters. */
	public List<RiskAssessmentRow> listForMerchant(String merchantId, String outcome, String reviewStatus,
			String paymentId, String startingAfter, int limit) {
		StringBuilder sql =
				new StringBuilder("select " + COLUMNS + " from risk_assessments where merchant_id = :merchantId");
		if (outcome != null) {
			sql.append(" and outcome = :outcome");
		}
		if (reviewStatus != null) {
			sql.append(" and review_status = :reviewStatus");
		}
		if (paymentId != null) {
			sql.append(" and payment_id = :paymentId");
		}
		if (startingAfter != null) {
			sql.append(" and (created_at, id) < (select created_at, id from risk_assessments "
					+ "where id = :startingAfter)");
		}
		sql.append(" order by created_at desc, id desc limit :limit");

		JdbcClient.StatementSpec spec = jdbc.sql(sql.toString()).param("merchantId", merchantId).param("limit", limit);
		if (outcome != null) {
			spec = spec.param("outcome", outcome);
		}
		if (reviewStatus != null) {
			spec = spec.param("reviewStatus", reviewStatus);
		}
		if (paymentId != null) {
			spec = spec.param("paymentId", paymentId);
		}
		if (startingAfter != null) {
			spec = spec.param("startingAfter", startingAfter);
		}
		return spec.query(RiskAssessmentRow.class).list();
	}

	public void review(String merchantId, String id, String reviewStatus, String reviewedBy) {
		jdbc.sql("update risk_assessments set review_status = :reviewStatus, reviewed_at = now(), "
						+ "reviewed_by = :reviewedBy where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id).param("reviewStatus", reviewStatus)
				.param("reviewedBy", reviewedBy)
				.update();
	}
}
