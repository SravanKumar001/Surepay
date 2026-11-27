package com.surepay.risk;

import java.time.Instant;
import java.util.Optional;

/**
 * Attempt data {@code risk} needs, owned by {@code payments}' {@code
 * payment_attempts} table. {@code payments} implements this
 * (docs/ARCHITECTURE.md section 2) so the dependency stays one-way:
 * {@code payments -> risk}, never {@code risk -> payments}.
 */
public interface AttemptHistory {

	/** Attempts on this instrument, any status, created at or after {@code since}. */
	long countAttempts(String merchantId, String instrumentFingerprint, Instant since);

	/** Failed attempts on this instrument created at or after {@code since}. */
	long countFailedAttempts(String merchantId, String instrumentFingerprint, Instant since);

	/** The instrument fingerprint of one merchant's own attempt, for blocklisting it by {@code attempt_id}. */
	Optional<String> fingerprintOf(String merchantId, String attemptId);
}
