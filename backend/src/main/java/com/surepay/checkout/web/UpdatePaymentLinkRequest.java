package com.surepay.checkout.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record UpdatePaymentLinkRequest(@NotBlank String title, String description, @NotNull Boolean active) {
}
