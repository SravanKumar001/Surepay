package com.surepay.payments;

import com.surepay.payments.repo.PaymentAttemptRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Finishes UPI attempts whose {@code resolve_at} has passed
 * (docs/ARCHITECTURE.md section 6). Runs independently of any request, so a
 * UPI payment resolves with no client connected and survives a backend
 * restart (docs/ROADMAP.md 04.5): the only state is {@code resolve_at} and
 * {@code status} in Postgres, never an in-memory timer.
 */
@Component
public class UpiResolver {

	private static final int BATCH_SIZE = 50;

	private final PaymentAttemptRepository attempts;
	private final PaymentService paymentService;

	public UpiResolver(PaymentAttemptRepository attempts, PaymentService paymentService) {
		this.attempts = attempts;
		this.paymentService = paymentService;
	}

	@Scheduled(fixedDelay = 2000)
	public void resolveDue() {
		for (String attemptId : attempts.findDueAttemptIds(BATCH_SIZE)) {
			paymentService.resolveUpiAttempt(attemptId);
		}
	}
}
