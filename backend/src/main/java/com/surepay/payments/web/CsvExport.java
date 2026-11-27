package com.surepay.payments.web;

import com.surepay.payments.domain.PaymentRow;
import java.util.List;

/**
 * CSV for the filtered payment list (docs/PRODUCT.md FR-TXN.4), neutralised
 * against spreadsheet formula injection: a field a spreadsheet would treat
 * as a formula gets a leading {@code '} (docs/ROADMAP.md 04.6). Only
 * {@code description} and {@code customer_email} are free text; every other
 * column is system-generated.
 */
final class CsvExport {

	private static final String HEADER =
			"id,amount,currency,status,description,customer_email,fee_amount,net_amount,created_at";

	private CsvExport() {
	}

	static String render(List<PaymentRow> rows) {
		StringBuilder sb = new StringBuilder(HEADER).append("\r\n");
		for (PaymentRow row : rows) {
			sb.append(cell(row.id())).append(',')
					.append(row.amount()).append(',')
					.append(cell(row.currency())).append(',')
					.append(cell(row.status())).append(',')
					.append(cell(row.description())).append(',')
					.append(cell(row.customerEmail())).append(',')
					.append(row.feeAmount()).append(',')
					.append(row.netAmount()).append(',')
					.append(cell(row.createdAt() == null ? null : row.createdAt().toString()))
					.append("\r\n");
		}
		return sb.toString();
	}

	private static String cell(String value) {
		if (value == null) {
			return "";
		}
		String safe = neutralizeFormula(value);
		boolean needsQuoting = safe.contains(",") || safe.contains("\"") || safe.contains("\n")
				|| safe.contains("\r");
		if (!needsQuoting) {
			return safe;
		}
		return "\"" + safe.replace("\"", "\"\"") + "\"";
	}

	private static String neutralizeFormula(String value) {
		if (!value.isEmpty() && "=+-@".indexOf(value.charAt(0)) >= 0) {
			return "'" + value;
		}
		return value;
	}
}
