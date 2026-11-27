package com.surepay.analytics.domain;

import java.time.LocalDate;

/** One Asia/Kolkata calendar day's refund volume. */
public record DailyRefundRow(LocalDate day, long refundVolume) {
}
