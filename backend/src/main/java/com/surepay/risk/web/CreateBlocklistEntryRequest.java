package com.surepay.risk.web;

import jakarta.validation.constraints.NotBlank;

/** {@code kind "email"} needs {@code value}; {@code kind "instrument"} needs {@code attempt_id} (docs/ARCHITECTURE.md section 7). */
public record CreateBlocklistEntryRequest(@NotBlank String kind, String value, String attemptId) {
}
