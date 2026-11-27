package com.surepay.risk.web;

import com.surepay.risk.RiskService;
import com.surepay.risk.domain.RiskAssessmentRow;
import com.surepay.risk.domain.RiskBlocklistRow;
import com.surepay.risk.domain.RiskRuleRow;
import com.surepay.shared.context.MerchantContext;
import com.surepay.shared.context.MerchantPrincipal;
import com.surepay.shared.web.ApiException;
import com.surepay.shared.web.ListResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Fraud rules, blocklist and review (docs/PRODUCT.md FR-RISK). Every
 * endpoint here is dashboard-only: an API key cannot read or change any of
 * it (docs/ROADMAP.md 07.4), unlike the rest of the merchant API.
 */
@RestController
@RequestMapping("/v1/risk")
public class RiskController {

	private static final Set<String> ACTIONS = Set.of("flag", "block");
	private static final Set<String> BLOCKLIST_KINDS = Set.of("email", "instrument");
	private static final Set<String> REVIEW_STATUSES = Set.of("safe", "fraud");

	private final RiskService risk;

	public RiskController(RiskService risk) {
		this.risk = risk;
	}

	@GetMapping("/rules")
	public List<RiskRuleResponse> listRules() {
		MerchantPrincipal principal = MerchantContext.requireSession();
		return risk.listRules(principal.merchantId()).stream().map(RiskController::toRuleResponse).toList();
	}

	@PutMapping("/rules/{type}")
	public RiskRuleResponse updateRule(@PathVariable String type, @Valid @RequestBody UpdateRiskRuleRequest body) {
		MerchantPrincipal principal = MerchantContext.requireSession();
		if (!ACTIONS.contains(body.action())) {
			throw validation("action must be \"flag\" or \"block\"", "action");
		}
		RiskRuleRow row = risk.updateRule(principal.merchantId(), type, body.enabled(), body.action(),
				body.thresholdAmount(), body.thresholdCount(), body.windowSeconds());
		return toRuleResponse(row);
	}

	@GetMapping("/blocklist")
	public List<RiskBlocklistResponse> listBlocklist() {
		MerchantPrincipal principal = MerchantContext.requireSession();
		return risk.listBlocklist(principal.merchantId()).stream().map(RiskController::toBlocklistResponse).toList();
	}

	@PostMapping("/blocklist")
	public RiskBlocklistResponse addToBlocklist(@Valid @RequestBody CreateBlocklistEntryRequest body) {
		MerchantPrincipal principal = MerchantContext.requireSession();
		if (!BLOCKLIST_KINDS.contains(body.kind())) {
			throw validation("kind must be \"email\" or \"instrument\"", "kind");
		}
		RiskBlocklistRow row;
		if ("email".equals(body.kind())) {
			if (body.value() == null || body.value().isBlank()) {
				throw validation("value is required for kind \"email\"", "value");
			}
			row = risk.addBlocklistEmail(principal.merchantId(), body.value());
		} else {
			if (body.attemptId() == null || body.attemptId().isBlank()) {
				throw validation("attempt_id is required for kind \"instrument\"", "attempt_id");
			}
			row = risk.addBlocklistInstrument(principal.merchantId(), body.attemptId());
		}
		return toBlocklistResponse(row);
	}

	@DeleteMapping("/blocklist/{id}")
	public void deleteFromBlocklist(@PathVariable String id) {
		MerchantPrincipal principal = MerchantContext.requireSession();
		risk.deleteBlocklistEntry(principal.merchantId(), id);
	}

	@GetMapping("/assessments")
	public ListResponse<RiskAssessmentResponse> listAssessments(
			@RequestParam(defaultValue = "20") int limit,
			@RequestParam(name = "starting_after", required = false) String startingAfter,
			@RequestParam(required = false) String outcome,
			@RequestParam(name = "review_status", required = false) String reviewStatus,
			@RequestParam(name = "payment_id", required = false) String paymentId) {
		MerchantPrincipal principal = MerchantContext.requireSession();
		int pageSize = Math.min(Math.max(limit, 1), 100);
		List<RiskAssessmentRow> rows = risk.listAssessments(principal.merchantId(), outcome, reviewStatus, paymentId,
				startingAfter, pageSize + 1);
		boolean hasMore = rows.size() > pageSize;
		var page = (hasMore ? rows.subList(0, pageSize) : rows).stream().map(RiskController::toAssessmentResponse)
				.toList();
		return new ListResponse<>(page, hasMore);
	}

	@PostMapping("/assessments/{id}/review")
	public RiskAssessmentResponse review(@PathVariable String id, @Valid @RequestBody ReviewAssessmentRequest body) {
		MerchantPrincipal principal = MerchantContext.requireSession();
		if (!REVIEW_STATUSES.contains(body.status())) {
			throw validation("status must be \"safe\" or \"fraud\"", "status");
		}
		RiskAssessmentRow row = risk.review(principal.merchantId(), id, body.status(), principal.userId());
		return toAssessmentResponse(row);
	}

	private static RiskRuleResponse toRuleResponse(RiskRuleRow row) {
		return new RiskRuleResponse(row.type(), row.enabled(), row.action(), row.thresholdAmount(),
				row.thresholdCount(), row.windowSeconds(), row.updatedAt());
	}

	private static RiskBlocklistResponse toBlocklistResponse(RiskBlocklistRow row) {
		return new RiskBlocklistResponse(row.id(), row.kind(), row.value(), row.createdAt());
	}

	private static RiskAssessmentResponse toAssessmentResponse(RiskAssessmentRow row) {
		return new RiskAssessmentResponse(row.id(), row.attemptId(), row.paymentId(), row.instrumentFingerprint(),
				row.outcome(), row.matchedRulesJson(), row.reviewStatus(), row.reviewedAt(), row.reviewedBy(),
				row.createdAt());
	}

	private static ApiException validation(String message, String param) {
		return ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "validation_error",
				message, param);
	}
}
