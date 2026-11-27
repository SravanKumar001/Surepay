package com.surepay.refunds.web;

import jakarta.validation.constraints.NotBlank;

/** {@code amount} omitted refunds the full remaining amount (docs/ARCHITECTURE.md section 7). */
public record CreateRefundRequest(@NotBlank String paymentId, Long amount, String reason) {
}
