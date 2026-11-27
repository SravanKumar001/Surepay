package com.surepay.analytics.web;

import java.time.LocalDate;
import java.util.List;

/** One point per day in the requested range, including days with no activity (docs/ROADMAP.md 09.2). */
public record TimeseriesResponse(List<Point> data) {

	public record Point(LocalDate date, long grossVolume, long paymentCount, long refundVolume) {
	}
}
