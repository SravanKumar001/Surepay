package com.surepay.payments.simulator;

import java.util.Map;
import java.util.Optional;

/**
 * The approved card test instruments (docs/PRODUCT.md section 3). Any other
 * number is rejected with {@code invalid_test_instrument} so real card
 * details can never be stored (docs/ROADMAP.md 04.2).
 */
public final class CardSimulator {

	/** Always blocked by the risk engine (docs/PRODUCT.md section 3; docs/ROADMAP.md 07.3), never by this table. */
	public static final String ALWAYS_BLOCKED_BY_RISK = "4100000000000019";

	public record Result(boolean success, String failureCode, String brand, String last4) {
	}

	private static final Map<String, Result> RESULTS = Map.of(
			"4242424242424242", new Result(true, null, "visa", "4242"),
			"5555555555554444", new Result(true, null, "mastercard", "4444"),
			"4000000000000002", new Result(false, "card_declined", "visa", "0002"),
			"4000000000009995", new Result(false, "insufficient_funds", "visa", "9995"),
			"4000000000000069", new Result(false, "expired_card", "visa", "0069"),
			"4000000000000127", new Result(false, "incorrect_cvc", "visa", "0127"),
			ALWAYS_BLOCKED_BY_RISK, new Result(true, null, "visa", "0019"));

	private CardSimulator() {
	}

	public static Optional<Result> lookup(String number) {
		return Optional.ofNullable(RESULTS.get(number));
	}
}
