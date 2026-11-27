package com.surepay.analytics.domain;

import java.time.LocalDate;

/** One Asia/Kolkata calendar day's gross volume and successful-payment count. */
public record DailyGrossRow(LocalDate day, long paymentCount, long grossVolume) {
}
