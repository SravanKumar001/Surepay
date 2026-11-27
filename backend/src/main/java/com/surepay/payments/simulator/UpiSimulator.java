package com.surepay.payments.simulator;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

/**
 * The approved UPI test instruments (docs/PRODUCT.md section 3). Any other
 * VPA is rejected with {@code invalid_test_instrument} (docs/ROADMAP.md
 * 04.2). A successful or failed resolution happens on the delay below, via
 * {@code payment_attempts.resolve_at} and the UPI resolver job — never a
 * timer held in memory, so it survives a backend restart (docs/ROADMAP.md
 * 04.5).
 */
public final class UpiSimulator {

	public record Result(boolean success, String failureCode, Duration delay) {
	}

	private static final Map<String, Result> RESULTS = Map.of(
			"success@surepay", new Result(true, null, Duration.ofSeconds(3)),
			"failure@surepay", new Result(false, "upi_declined", Duration.ofSeconds(3)),
			"delayed@surepay", new Result(true, null, Duration.ofSeconds(30)),
			"timeout@surepay", new Result(false, "upi_timeout", Duration.ofMinutes(5)));

	private UpiSimulator() {
	}

	public static Optional<Result> lookup(String vpa) {
		return Optional.ofNullable(RESULTS.get(vpa));
	}
}
