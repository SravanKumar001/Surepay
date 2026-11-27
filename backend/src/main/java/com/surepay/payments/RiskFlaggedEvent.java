package com.surepay.payments;

import java.util.List;

/** Published synchronously when risk flags (not blocks) a confirm attempt (docs/PRODUCT.md FR-WH.2). */
public record RiskFlaggedEvent(String merchantId, String paymentId, String attemptId, List<String> matchedRules) {
}
