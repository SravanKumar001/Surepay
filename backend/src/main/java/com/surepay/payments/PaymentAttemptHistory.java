package com.surepay.payments;

import com.surepay.payments.repo.PaymentAttemptRepository;
import com.surepay.risk.AttemptHistory;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * {@code payments} implements {@code risk}'s {@link AttemptHistory} so the
 * module dependency stays one-way (docs/ARCHITECTURE.md section 2):
 * {@code payments} depends on {@code risk}, and {@code risk} never depends
 * on {@code payments} — it is handed this implementation by Spring instead.
 */
@Component
public class PaymentAttemptHistory implements AttemptHistory {

	private final PaymentAttemptRepository attempts;

	public PaymentAttemptHistory(PaymentAttemptRepository attempts) {
		this.attempts = attempts;
	}

	@Override
	public long countAttempts(String merchantId, String instrumentFingerprint, Instant since) {
		return attempts.countSince(merchantId, instrumentFingerprint, since);
	}

	@Override
	public long countFailedAttempts(String merchantId, String instrumentFingerprint, Instant since) {
		return attempts.countFailedSince(merchantId, instrumentFingerprint, since);
	}

	@Override
	public Optional<String> fingerprintOf(String merchantId, String attemptId) {
		return attempts.findFingerprint(merchantId, attemptId);
	}
}
