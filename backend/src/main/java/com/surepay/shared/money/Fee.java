package com.surepay.shared.money;

/**
 * Integer-paise fee math (docs/ARCHITECTURE.md section 4): basis points of
 * an amount, rounded half-up to the paisa, using only integer arithmetic.
 */
public final class Fee {

	private Fee() {
	}

	public static long compute(long amount, int bps) {
		return (amount * bps + 5000) / 10000;
	}
}
