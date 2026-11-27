package com.surepay.payments.simulator;

import java.util.Map;
import java.util.Optional;

/**
 * The approved card test instruments (docs/PRODUCT.md section 3). Any other
 * number is rejected with {@code invalid_test_instrument} so real card
 * details can never be stored (docs/ROADMAP.md 04.2). {@code 4100000000000019}
 * ("blocked_by_risk") is intentionally not in this table yet: its documented
 * result arrives with the risk module in Phase 07 (docs/ROADMAP.md 04.1), so
 * today it is simply an unrecognised number like any other.
 */
public final class CardSimulator {

	public record Result(boolean success, String failureCode, String brand, String last4) {
	}

	private static final Map<String, Result> RESULTS = Map.of(
			"4242424242424242", new Result(true, null, "visa", "4242"),
			"5555555555554444", new Result(true, null, "mastercard", "4444"),
			"4000000000000002", new Result(false, "card_declined", "visa", "0002"),
			"4000000000009995", new Result(false, "insufficient_funds", "visa", "9995"),
			"4000000000000069", new Result(false, "expired_card", "visa", "0069"),
			"4000000000000127", new Result(false, "incorrect_cvc", "visa", "0127"));

	private CardSimulator() {
	}

	public static Optional<Result> lookup(String number) {
		return Optional.ofNullable(RESULTS.get(number));
	}
}
