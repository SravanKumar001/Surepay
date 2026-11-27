package com.surepay.identity;

/**
 * Every merchant account is {@code OWNER} in v1 (docs/PRODUCT.md FR-AUTH.4).
 * The enum and the checks that use it are real so a second role (for
 * example a risk-reviewer role in Phase 07) slots in without rework; it
 * does not imply multi-user merchant accounts, which stay out of scope.
 */
public enum Role {
	OWNER;

	public static final String OWNER_VALUE = "owner";

	public String value() {
		return OWNER_VALUE;
	}
}
