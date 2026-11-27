package com.surepay.analytics.domain;

/** Attempts completed in a date range, for the success rate (docs/PRODUCT.md FR-ANL). */
public record AttemptTotalsRow(long succeededCount, long failedCount) {
}
