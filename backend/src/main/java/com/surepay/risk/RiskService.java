package com.surepay.risk;

import com.surepay.risk.domain.RiskAssessmentRow;
import com.surepay.risk.domain.RiskBlocklistRow;
import com.surepay.risk.domain.RiskRuleRow;
import com.surepay.risk.repo.RiskAssessmentRepository;
import com.surepay.risk.repo.RiskBlocklistRepository;
import com.surepay.risk.repo.RiskRuleRepository;
import com.surepay.shared.id.IdGenerator;
import com.surepay.shared.web.ApiException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Deterministic, explainable fraud rules evaluated on every confirm
 * (docs/PRODUCT.md FR-RISK). No opaque score: every outcome names the rules
 * that matched.
 */
@Service
public class RiskService {

	/**
	 * {@code 4100000000000019} always gives {@code blocked_by_risk}
	 * (docs/PRODUCT.md section 3), independent of any merchant's own rule
	 * configuration — so it is not a {@code risk_rules} row at all.
	 */
	public static final String TEST_INSTRUMENT_RULE = "test_instrument";

	private final RiskRuleRepository rules;
	private final RiskBlocklistRepository blocklist;
	private final RiskAssessmentRepository assessments;
	private final AttemptHistory attemptHistory;
	private final ObjectMapper json;

	public RiskService(RiskRuleRepository rules, RiskBlocklistRepository blocklist,
			RiskAssessmentRepository assessments, AttemptHistory attemptHistory, ObjectMapper json) {
		this.rules = rules;
		this.blocklist = blocklist;
		this.assessments = assessments;
		this.attemptHistory = attemptHistory;
		this.json = json;
	}

	public record Assessment(RiskOutcome outcome, List<String> matchedRules) {
	}

	/**
	 * Evaluates every enabled rule for this merchant against one attempt,
	 * before the simulator runs (docs/ARCHITECTURE.md section 6). Read-only;
	 * {@link #recordAssessment} persists the result once the attempt itself
	 * has been inserted (its id is a foreign key on the assessment row).
	 */
	public Assessment assess(String merchantId, long amount, String instrumentFingerprint, String customerEmail,
			boolean alwaysBlockedInstrument) {
		rules.ensureDefaults(merchantId);
		List<String> matched = new ArrayList<>();
		RiskOutcome outcome = RiskOutcome.ALLOW;

		if (alwaysBlockedInstrument) {
			matched.add(TEST_INSTRUMENT_RULE);
			outcome = RiskOutcome.BLOCK;
		}

		for (RiskRuleRow rule : rules.listForMerchant(merchantId)) {
			if (!rule.enabled() || !matches(rule, amount, instrumentFingerprint, customerEmail, merchantId)) {
				continue;
			}
			matched.add(rule.type());
			if ("block".equals(rule.action())) {
				outcome = RiskOutcome.BLOCK;
			} else if (outcome != RiskOutcome.BLOCK) {
				outcome = RiskOutcome.FLAG;
			}
		}
		return new Assessment(outcome, matched);
	}

	private boolean matches(RiskRuleRow rule, long amount, String fingerprint, String customerEmail,
			String merchantId) {
		return switch (rule.type()) {
			case "amount_threshold" -> rule.thresholdAmount() != null && amount > rule.thresholdAmount();
			case "attempt_velocity" -> rule.thresholdCount() != null && rule.windowSeconds() != null
					&& attemptHistory.countAttempts(merchantId, fingerprint, windowStart(rule)) >= rule.thresholdCount();
			case "decline_velocity" -> rule.thresholdCount() != null && rule.windowSeconds() != null
					&& attemptHistory.countFailedAttempts(merchantId, fingerprint, windowStart(rule))
							>= rule.thresholdCount();
			case "blocklist" -> blocklist.contains(merchantId, "instrument", fingerprint)
					|| (customerEmail != null && blocklist.contains(merchantId, "email", customerEmail.toLowerCase()));
			default -> false;
		};
	}

	private static Instant windowStart(RiskRuleRow rule) {
		return Instant.now().minusSeconds(rule.windowSeconds());
	}

	/** Persists the assessment; a {@code flag} outcome opens a review, others never need one. */
	@Transactional
	public void recordAssessment(String merchantId, String attemptId, String paymentId, String instrumentFingerprint,
			Assessment assessment) {
		String id = IdGenerator.next("risk");
		String matchedRulesJson = json.writeValueAsString(assessment.matchedRules());
		String reviewStatus = assessment.outcome() == RiskOutcome.FLAG ? "open" : null;
		assessments.insert(id, merchantId, attemptId, paymentId, instrumentFingerprint, assessment.outcome().value(),
				matchedRulesJson, reviewStatus);
	}

	public List<RiskRuleRow> listRules(String merchantId) {
		rules.ensureDefaults(merchantId);
		return rules.listForMerchant(merchantId);
	}

	public RiskRuleRow updateRule(String merchantId, String type, boolean enabled, String action,
			Long thresholdAmount, Integer thresholdCount, Integer windowSeconds) {
		rules.ensureDefaults(merchantId);
		rules.find(merchantId, type).orElseThrow(RiskService::ruleNotFound);
		rules.update(merchantId, type, enabled, action, thresholdAmount, thresholdCount, windowSeconds);
		return rules.find(merchantId, type).orElseThrow();
	}

	public List<RiskBlocklistRow> listBlocklist(String merchantId) {
		return blocklist.listForMerchant(merchantId);
	}

	public RiskBlocklistRow addBlocklistEmail(String merchantId, String email) {
		blocklist.insert(IdGenerator.next("blk"), merchantId, "email", email.toLowerCase());
		return findBlocklistEntry(merchantId, "email", email.toLowerCase());
	}

	public RiskBlocklistRow addBlocklistInstrument(String merchantId, String attemptId) {
		String fingerprint = attemptHistory.fingerprintOf(merchantId, attemptId)
				.orElseThrow(() -> ApiException.of(HttpStatus.NOT_FOUND, "invalid_request_error", "not_found",
						"Attempt not found", "attempt_id"));
		blocklist.insert(IdGenerator.next("blk"), merchantId, "instrument", fingerprint);
		return findBlocklistEntry(merchantId, "instrument", fingerprint);
	}

	/** Same row whether this call inserted it or it was already there (the unique constraint is a no-op insert). */
	private RiskBlocklistRow findBlocklistEntry(String merchantId, String kind, String value) {
		return blocklist.listForMerchant(merchantId).stream()
				.filter(r -> r.kind().equals(kind) && r.value().equals(value))
				.findFirst()
				.orElseThrow();
	}

	public void deleteBlocklistEntry(String merchantId, String id) {
		blocklist.findForMerchant(merchantId, id).orElseThrow(RiskService::blocklistNotFound);
		blocklist.delete(merchantId, id);
	}

	public List<RiskAssessmentRow> listAssessments(String merchantId, String outcome, String reviewStatus,
			String paymentId, String startingAfter, int limit) {
		return assessments.listForMerchant(merchantId, outcome, reviewStatus, paymentId, startingAfter, limit);
	}

	public RiskAssessmentRow review(String merchantId, String id, String reviewStatus, String reviewedBy) {
		RiskAssessmentRow assessment = assessments.findForMerchant(merchantId, id)
				.orElseThrow(RiskService::assessmentNotFound);
		if (!"open".equals(assessment.reviewStatus())) {
			throw ApiException.of(HttpStatus.CONFLICT, "invalid_request_error", "invalid_state_transition",
					"Only an open, flagged assessment can be reviewed");
		}
		assessments.review(merchantId, id, reviewStatus, reviewedBy);
		return assessments.findForMerchant(merchantId, id).orElseThrow();
	}

	private static ApiException ruleNotFound() {
		return ApiException.of(HttpStatus.NOT_FOUND, "invalid_request_error", "not_found", "Rule not found");
	}

	private static ApiException blocklistNotFound() {
		return ApiException.of(HttpStatus.NOT_FOUND, "invalid_request_error", "not_found",
				"Blocklist entry not found");
	}

	private static ApiException assessmentNotFound() {
		return ApiException.of(HttpStatus.NOT_FOUND, "invalid_request_error", "not_found", "Assessment not found");
	}
}
