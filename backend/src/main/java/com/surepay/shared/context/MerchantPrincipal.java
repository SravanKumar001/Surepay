package com.surepay.shared.context;

/**
 * The authenticated caller, resolved by {@code identity} from the access
 * token and made available to every module through {@link MerchantContext}.
 * {@code role} exists so an endpoint can require a specific role; every
 * account is {@code "owner"} in v1 (docs/PRODUCT.md FR-AUTH.4).
 */
public record MerchantPrincipal(String merchantId, String userId, String role, boolean apiKey) {

	public boolean hasRole(String required) {
		return role.equals(required);
	}
}
