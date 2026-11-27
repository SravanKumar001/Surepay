package com.surepay.identity.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateMerchantProfileRequest(
		@NotBlank @Size(max = 200) String name,
		@Min(0) @Max(10000) int cardFeeBps,
		@Min(0) @Max(10000) int upiFeeBps) {
}
