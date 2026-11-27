package com.surepay.analytics.domain;

/** Succeeded payments in a date range, split by the method of their succeeded attempt. */
public record MethodTotalsRow(String method, long count, long grossVolume) {
}
