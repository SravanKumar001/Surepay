package com.surepay.shared.money;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Half-up rounding at its exact boundary (docs/ROADMAP.md 03.4). */
class FeeTest {

	@Test
	void roundsExactlyHalfUp() {
		assertThat(Fee.compute(1, 5000)).isEqualTo(1);
	}

	@Test
	void roundsJustBelowHalfDown() {
		assertThat(Fee.compute(1, 4999)).isEqualTo(0);
	}

	@Test
	void roundsJustAboveHalfUp() {
		assertThat(Fee.compute(1, 5001)).isEqualTo(1);
	}

	@Test
	void cardDefaultOnATypicalAmount() {
		// docs/PRODUCT.md FR-LED.4: card 2.00% = 200 bps.
		assertThat(Fee.compute(10_000, 200)).isEqualTo(200);
	}

	@Test
	void zeroBpsIsZeroFee() {
		assertThat(Fee.compute(10_000, 0)).isEqualTo(0);
	}
}
