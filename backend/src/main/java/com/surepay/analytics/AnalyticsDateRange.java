package com.surepay.analytics;

import com.surepay.shared.web.ApiException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.LongStream;
import org.springframework.http.HttpStatus;

/**
 * A reporting range of whole Asia/Kolkata days, inclusive (docs/PRODUCT.md
 * FR-ANL; docs/ARCHITECTURE.md section 7: "from, to (dates, inclusive, max
 * 366 days)"). Converts to a half-open UTC instant range for querying
 * {@code timestamptz} columns: [from's midnight IST, the day after to's
 * midnight IST).
 */
public record AnalyticsDateRange(LocalDate from, LocalDate to) {

	private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
	private static final int MAX_DAYS = 366;

	public static AnalyticsDateRange of(LocalDate from, LocalDate to) {
		if (to.isBefore(from)) {
			throw ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "invalid_date_range",
					"\"to\" must not be before \"from\"", "to");
		}
		if (ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) {
			throw ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "date_range_too_large",
					"The range must not exceed " + MAX_DAYS + " days", "to");
		}
		return new AnalyticsDateRange(from, to);
	}

	public Instant fromInstant() {
		return from.atStartOfDay(KOLKATA).toInstant();
	}

	/** Exclusive upper bound: the instant the day after {@code to} begins, in Asia/Kolkata. */
	public Instant toExclusiveInstant() {
		return to.plusDays(1).atStartOfDay(KOLKATA).toInstant();
	}

	/** Every calendar day in the range, from first to last. */
	public List<LocalDate> days() {
		long count = ChronoUnit.DAYS.between(from, to) + 1;
		return LongStream.range(0, count).mapToObj(from::plusDays).toList();
	}
}
