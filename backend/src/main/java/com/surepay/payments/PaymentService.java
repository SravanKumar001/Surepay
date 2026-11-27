package com.surepay.payments;

import com.surepay.identity.repo.MerchantRepository;
import com.surepay.ledger.LedgerPostingService;
import com.surepay.ledger.SourceType;
import com.surepay.payments.domain.PaymentAttemptRow;
import com.surepay.payments.domain.PaymentRow;
import com.surepay.payments.repo.PaymentAttemptRepository;
import com.surepay.payments.repo.PaymentFilters;
import com.surepay.payments.repo.PaymentRepository;
import com.surepay.payments.simulator.CardSimulator;
import com.surepay.payments.simulator.UpiSimulator;
import com.surepay.risk.RiskOutcome;
import com.surepay.risk.RiskService;
import com.surepay.shared.id.HmacKeyProvider;
import com.surepay.shared.id.IdGenerator;
import com.surepay.shared.money.Fee;
import com.surepay.shared.web.ApiException;
import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payment intents, simulated confirmation and cancellation
 * (docs/ARCHITECTURE.md section 6 "Confirm (one transaction)"). A confirm
 * assesses risk before applying either outcome: a block fails the attempt
 * without ever consulting the simulator, so it can never succeed or post a
 * ledger entry (docs/ROADMAP.md 07.2).
 */
@Service
public class PaymentService {

	private static final Pattern CVC = Pattern.compile("\\d{3}");

	private final PaymentRepository payments;
	private final PaymentAttemptRepository attempts;
	private final MerchantRepository merchants;
	private final LedgerPostingService ledger;
	private final RiskService risk;
	private final HmacKeyProvider hmac;
	private final ApplicationEventPublisher events;

	public PaymentService(PaymentRepository payments, PaymentAttemptRepository attempts,
			MerchantRepository merchants, LedgerPostingService ledger, RiskService risk, HmacKeyProvider hmac,
			ApplicationEventPublisher events) {
		this.payments = payments;
		this.attempts = attempts;
		this.merchants = merchants;
		this.ledger = ledger;
		this.risk = risk;
		this.hmac = hmac;
		this.events = events;
	}

	@Transactional
	public PaymentRow create(String merchantId, long amount, String description, String customerEmail,
			String metadataJson) {
		return create(merchantId, amount, description, customerEmail, metadataJson, "api");
	}

	/** {@code source} is one of {@code api|checkout|payment_link} (docs/ARCHITECTURE.md section 5). */
	@Transactional
	public PaymentRow create(String merchantId, long amount, String description, String customerEmail,
			String metadataJson, String source) {
		if (amount < 100 || amount > 100_000_000) {
			throw ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "amount_out_of_range",
					"Amount must be between ₹1.00 and ₹10,00,000.00", "amount");
		}
		String id = IdGenerator.next("pay");
		payments.insert(id, merchantId, amount, description, customerEmail, metadataJson, source);
		return payments.findForMerchant(merchantId, id).orElseThrow();
	}

	public record ConfirmedWithAttempt(PaymentRow payment, PaymentAttemptRow attempt) {
	}

	@Transactional
	public ConfirmedWithAttempt confirmCard(String merchantId, String paymentId, String number, int expMonth,
			int expYear, String cvc) {
		PaymentRow payment = lockConfirmable(merchantId, paymentId);
		validateCardShape(expMonth, expYear, cvc);
		CardSimulator.Result result = CardSimulator.lookup(number).orElseThrow(PaymentService::invalidInstrument);
		String fingerprint = hmac.hex("card:" + number);
		boolean sentinel = CardSimulator.ALWAYS_BLOCKED_BY_RISK.equals(number);

		RiskService.Assessment assessment = risk.assess(merchantId, payment.amount(), fingerprint,
				payment.customerEmail(), sentinel);
		boolean blocked = assessment.outcome() == RiskOutcome.BLOCK;
		boolean succeeded = !blocked && result.success();

		String attemptId = IdGenerator.next("att");
		String failureCode = blocked ? "blocked_by_risk" : result.failureCode();
		attempts.insertCardAttempt(attemptId, merchantId, paymentId, succeeded ? "succeeded" : "failed", failureCode,
				result.brand(), result.last4(), expMonth, expYear, fingerprint);
		risk.recordAssessment(merchantId, attemptId, paymentId, fingerprint, assessment);
		publishIfFlagged(merchantId, paymentId, attemptId, assessment);

		PaymentRow updated =
				succeeded ? succeed(merchantId, payment, "card") : reopen(merchantId, paymentId, attemptId, failureCode);
		return new ConfirmedWithAttempt(updated, attempts.findById(attemptId).orElseThrow());
	}

	@Transactional
	public ConfirmedWithAttempt confirmUpi(String merchantId, String paymentId, String vpa) {
		PaymentRow payment = lockConfirmable(merchantId, paymentId);
		UpiSimulator.Result result = UpiSimulator.lookup(vpa).orElseThrow(PaymentService::invalidInstrument);
		String fingerprint = hmac.hex("upi:" + vpa);

		RiskService.Assessment assessment = risk.assess(merchantId, payment.amount(), fingerprint,
				payment.customerEmail(), false);

		String attemptId = IdGenerator.next("att");
		if (assessment.outcome() == RiskOutcome.BLOCK) {
			attempts.insertBlockedUpiAttempt(attemptId, merchantId, paymentId, vpa, fingerprint);
			risk.recordAssessment(merchantId, attemptId, paymentId, fingerprint, assessment);
			PaymentRow updated = reopen(merchantId, paymentId, attemptId, "blocked_by_risk");
			return new ConfirmedWithAttempt(updated, attempts.findById(attemptId).orElseThrow());
		}

		Instant resolveAt = Instant.now().plus(result.delay());
		attempts.insertUpiAttempt(attemptId, merchantId, paymentId, vpa, fingerprint, resolveAt);
		payments.markProcessing(merchantId, paymentId);
		risk.recordAssessment(merchantId, attemptId, paymentId, fingerprint, assessment);
		publishIfFlagged(merchantId, paymentId, attemptId, assessment);

		PaymentRow updated = payments.findForMerchant(merchantId, paymentId).orElseThrow();
		return new ConfirmedWithAttempt(updated, attempts.findById(attemptId).orElseThrow());
	}

	/** Called by the UPI resolver job for one due attempt, each in its own transaction. */
	@Transactional
	public void resolveUpiAttempt(String attemptId) {
		PaymentAttemptRow attempt = attempts.findById(attemptId).orElse(null);
		if (attempt == null || !"processing".equals(attempt.status())) {
			return; // already resolved by an earlier tick; nothing to do
		}
		PaymentRow payment = payments.lockForMerchant(attempt.merchantId(), attempt.paymentId()).orElseThrow();
		UpiSimulator.Result result = UpiSimulator.lookup(attempt.upiVpa()).orElseThrow();

		if (result.success()) {
			attempts.markSucceeded(attemptId);
			succeed(attempt.merchantId(), payment, "upi");
		} else {
			attempts.markFailed(attemptId, result.failureCode());
			reopen(attempt.merchantId(), attempt.paymentId(), attemptId, result.failureCode());
		}
	}

	@Transactional
	public PaymentRow cancel(String merchantId, String paymentId) {
		PaymentRow payment = payments.lockForMerchant(merchantId, paymentId)
				.orElseThrow(PaymentService::notFound);
		if (!PaymentStatus.REQUIRES_PAYMENT_METHOD.value().equals(payment.status())) {
			throw ApiException.of(HttpStatus.CONFLICT, "invalid_request_error", "invalid_state_transition",
					"Only a payment awaiting a payment method can be canceled");
		}
		payments.cancel(merchantId, paymentId);
		PaymentRow updated = payments.findForMerchant(merchantId, paymentId).orElseThrow();
		events.publishEvent(new PaymentCanceledEvent(merchantId, paymentId, updated.amount(), updated.currency()));
		return updated;
	}

	public record RefundApplication(PaymentRow payment, long amount) {
	}

	/**
	 * Locks the payment and raises {@code amount_refunded} (docs/ARCHITECTURE.md
	 * section 6: "Refunds lock the payment row, check amount − amount_refunded
	 * ..."). {@code requestedAmount} null means the full remaining amount.
	 * Called by {@code refunds} inside its own transaction, which also posts
	 * the ledger entry and inserts the refund row.
	 */
	@Transactional
	public RefundApplication applyRefund(String merchantId, String paymentId, Long requestedAmount) {
		PaymentRow payment = payments.lockForMerchant(merchantId, paymentId).orElseThrow(PaymentService::notFound);
		if (!PaymentStatus.SUCCEEDED.value().equals(payment.status())) {
			throw ApiException.of(HttpStatus.CONFLICT, "invalid_request_error", "invalid_state_transition",
					"Only a succeeded payment can be refunded");
		}
		long remaining = payment.amount() - payment.amountRefunded();
		long amount = requestedAmount != null ? requestedAmount : remaining;
		if (amount <= 0 || amount > remaining) {
			throw ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error",
					"amount_exceeds_refundable", "Refund amount must be positive and no more than the amount left "
							+ "to refund", "amount");
		}
		payments.markRefunded(merchantId, paymentId, payment.amountRefunded() + amount);
		return new RefundApplication(payments.findForMerchant(merchantId, paymentId).orElseThrow(), amount);
	}

	public PaymentRow get(String merchantId, String paymentId) {
		return payments.findForMerchant(merchantId, paymentId).orElseThrow(PaymentService::notFound);
	}

	public List<PaymentAttemptRow> attemptsFor(String merchantId, String paymentId) {
		return attempts.listForPayment(merchantId, paymentId);
	}

	public List<PaymentRow> list(String merchantId, PaymentFilters filters, String startingAfter, int limit) {
		return payments.listForMerchant(merchantId, filters, startingAfter, limit);
	}

	public List<PaymentRow> export(String merchantId, PaymentFilters filters) {
		return payments.exportForMerchant(merchantId, filters);
	}

	private PaymentRow lockConfirmable(String merchantId, String paymentId) {
		PaymentRow payment = payments.lockForMerchant(merchantId, paymentId).orElseThrow(PaymentService::notFound);
		if (!PaymentStatus.REQUIRES_PAYMENT_METHOD.value().equals(payment.status())) {
			throw ApiException.of(HttpStatus.CONFLICT, "invalid_request_error", "invalid_state_transition",
					"This payment cannot be confirmed in its current state");
		}
		return payment;
	}

	private PaymentRow succeed(String merchantId, PaymentRow payment, String method) {
		var feeRates = merchants.findFeeRates(merchantId).orElseThrow();
		int bps = "card".equals(method) ? feeRates.cardFeeBps() : feeRates.upiFeeBps();
		long fee = Fee.compute(payment.amount(), bps);
		payments.markSucceeded(merchantId, payment.id(), fee);
		ledger.post(merchantId, SourceType.PAYMENT, payment.id(), payment.id(), payment.amount(), fee,
				payment.description());
		PaymentRow updated = payments.findForMerchant(merchantId, payment.id()).orElseThrow();
		events.publishEvent(new PaymentSucceededEvent(merchantId, payment.id(), updated.amount(),
				updated.currency(), updated.feeAmount(), updated.netAmount()));
		return updated;
	}

	private PaymentRow reopen(String merchantId, String paymentId, String attemptId, String failureCode) {
		payments.reopen(merchantId, paymentId);
		PaymentRow updated = payments.findForMerchant(merchantId, paymentId).orElseThrow();
		events.publishEvent(
				new PaymentFailedEvent(merchantId, paymentId, attemptId, updated.amount(), updated.currency(),
						failureCode));
		return updated;
	}

	private void publishIfFlagged(String merchantId, String paymentId, String attemptId,
			RiskService.Assessment assessment) {
		if (assessment.outcome() == RiskOutcome.FLAG) {
			events.publishEvent(new RiskFlaggedEvent(merchantId, paymentId, attemptId, assessment.matchedRules()));
		}
	}

	private static void validateCardShape(int expMonth, int expYear, String cvc) {
		if (expMonth < 1 || expMonth > 12) {
			throw ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "validation_error",
					"exp_month must be between 1 and 12", "exp_month");
		}
		if (!CVC.matcher(cvc).matches()) {
			throw ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "validation_error",
					"cvc must be exactly 3 digits", "cvc");
		}
		YearMonth expiry = YearMonth.of(expYear, expMonth);
		if (!expiry.isAfter(YearMonth.now())) {
			throw ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "validation_error",
					"Card has expired", "exp_year");
		}
	}

	private static ApiException invalidInstrument() {
		return ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "invalid_test_instrument",
				"This test card or UPI ID is not recognised");
	}

	private static ApiException notFound() {
		return ApiException.of(HttpStatus.NOT_FOUND, "invalid_request_error", "not_found", "Payment not found");
	}
}
