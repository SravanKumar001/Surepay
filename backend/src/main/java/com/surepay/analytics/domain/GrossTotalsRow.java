package com.surepay.analytics.domain;

/** Succeeded-payment count and gross volume for a date range. */
public record GrossTotalsRow(long paymentCount, long grossVolume) {
}
