package com.surepay.risk.web;

import jakarta.validation.constraints.NotBlank;

/** {@code status} is {@code "safe"} or {@code "fraud"} (docs/PRODUCT.md FR-RISK.4). */
public record ReviewAssessmentRequest(@NotBlank String status) {
}
