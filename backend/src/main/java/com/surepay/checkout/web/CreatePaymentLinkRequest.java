package com.surepay.checkout.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreatePaymentLinkRequest(@NotBlank String title, String description, @NotNull Long amount) {
}
