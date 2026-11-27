package com.surepay.identity.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
		@NotBlank @Size(max = 200) String businessName,
		@NotBlank @Email @Size(max = 320) String email,
		@NotNull String password) {
}
