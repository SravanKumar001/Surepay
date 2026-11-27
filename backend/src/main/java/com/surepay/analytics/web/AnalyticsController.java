package com.surepay.analytics.web;

import com.surepay.analytics.AnalyticsDateRange;
import com.surepay.analytics.domain.AttemptTotalsRow;
import com.surepay.analytics.domain.DailyGrossRow;
import com.surepay.analytics.domain.DailyRefundRow;
import com.surepay.analytics.domain.GrossTotalsRow;
import com.surepay.analytics.repo.AnalyticsRepository;
import com.surepay.shared.context.MerchantContext;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Date-ranged financial reporting (docs/PRODUCT.md FR-ANL; docs/ROADMAP.md
 * Phase 09), computed straight from the database for a single merchant.
 * Dashboard-only, like risk and webhook configuration (docs/ARCHITECTURE.md
 * section 7: "S" with no "K").
 */
@RestController
@RequestMapping("/v1/analytics")
public class AnalyticsController {

	private final AnalyticsRepository repository;

	public AnalyticsController(AnalyticsRepository repository) {
		this.repository = repository;
	}

	@GetMapping("/summary")
	public AnalyticsSummaryResponse summary(@RequestParam LocalDate from, @RequestParam LocalDate to) {
		String merchantId = MerchantContext.requireSession().merchantId();
		AnalyticsDateRange range = AnalyticsDateRange.of(from, to);

		GrossTotalsRow gross = repository.grossTotals(merchantId, range);
		long refundVolume = repository.refundVolume(merchantId, range);
		long fees = repository.fees(merchantId, range);
		long netVolume = gross.grossVolume() - refundVolume - fees;

		AttemptTotalsRow attempts = repository.attemptTotals(merchantId, range);
		long completedAttempts = attempts.succeededCount() + attempts.failedCount();
		Double successRate =
				completedAttempts == 0 ? null : (double) attempts.succeededCount() / completedAttempts;
		Long averagePayment = gross.paymentCount() == 0 ? null : gross.grossVolume() / gross.paymentCount();

		List<AnalyticsSummaryResponse.MethodBreakdown> byMethod = repository.methodTotals(merchantId, range).stream()
				.map(AnalyticsSummaryResponse.MethodBreakdown::from).toList();

		return new AnalyticsSummaryResponse(from, to, gross.grossVolume(), refundVolume, fees, netVolume,
				gross.paymentCount(), successRate, averagePayment, byMethod);
	}

	@GetMapping("/timeseries")
	public TimeseriesResponse timeseries(@RequestParam LocalDate from, @RequestParam LocalDate to) {
		String merchantId = MerchantContext.requireSession().merchantId();
		AnalyticsDateRange range = AnalyticsDateRange.of(from, to);

		Map<LocalDate, DailyGrossRow> grossByDay = new HashMap<>();
		for (DailyGrossRow row : repository.dailyGross(merchantId, range)) {
			grossByDay.put(row.day(), row);
		}
		Map<LocalDate, Long> refundByDay = new HashMap<>();
		for (DailyRefundRow row : repository.dailyRefunds(merchantId, range)) {
			refundByDay.put(row.day(), row.refundVolume());
		}

		List<TimeseriesResponse.Point> points = range.days().stream()
				.map(day -> {
					DailyGrossRow g = grossByDay.get(day);
					long refund = refundByDay.getOrDefault(day, 0L);
					return new TimeseriesResponse.Point(day, g == null ? 0 : g.grossVolume(),
							g == null ? 0 : g.paymentCount(), refund);
				})
				.toList();
		return new TimeseriesResponse(points);
	}
}
