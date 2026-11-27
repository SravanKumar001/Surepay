package com.surepay.analytics.web;

import com.surepay.analytics.domain.MethodTotalsRow;
import java.time.LocalDate;
import java.util.List;

/** docs/ARCHITECTURE.md section 7 "Analytics summary" payload. */
public record AnalyticsSummaryResponse(
		LocalDate from,
		LocalDate to,
		long grossVolume,
		long refundVolume,
		long fees,
		long netVolume,
		long paymentCount,
		Double successRate,
		Long averagePayment,
		List<MethodBreakdown> byMethod) {

	/** A ratio with no denominator is {@code null} (docs/PRODUCT.md FR-ANL), never 0. */
	public record MethodBreakdown(String method, long count, long grossVolume) {
		public static MethodBreakdown from(MethodTotalsRow row) {
			return new MethodBreakdown(row.method(), row.count(), row.grossVolume());
		}
	}
}
