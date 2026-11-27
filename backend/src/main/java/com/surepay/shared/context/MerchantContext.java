package com.surepay.shared.context;

import com.surepay.shared.web.ApiException;
import org.springframework.http.HttpStatus;

/**
 * Request-scoped holder for the current {@link MerchantPrincipal}. Set by
 * {@code identity}'s authentication filter at the start of a request and
 * cleared at the end, so every module can read the authenticated merchant
 * without depending on {@code identity} directly. Every query scoped to a
 * merchant must take its {@code merchant_id} from here, never from request
 * input (docs/AGENTS.md "Merchant isolation").
 */
public final class MerchantContext {

	private static final ThreadLocal<MerchantPrincipal> CURRENT = new ThreadLocal<>();

	private MerchantContext() {
	}

	public static void set(MerchantPrincipal principal) {
		CURRENT.set(principal);
	}

	public static MerchantPrincipal get() {
		return CURRENT.get();
	}

	public static void clear() {
		CURRENT.remove();
	}

	/** The current principal, or a 401 if the request is unauthenticated. */
	public static MerchantPrincipal require() {
		MerchantPrincipal principal = CURRENT.get();
		if (principal == null) {
			throw ApiException.of(HttpStatus.UNAUTHORIZED, "invalid_request_error", "unauthenticated",
					"Sign in to continue");
		}
		return principal;
	}

	/** {@link #require()}, and also requires the given role. */
	public static MerchantPrincipal requireRole(String role) {
		MerchantPrincipal principal = require();
		if (!principal.hasRole(role)) {
			throw ApiException.of(HttpStatus.FORBIDDEN, "invalid_request_error", "role_required",
					"This action requires the '" + role + "' role");
		}
		return principal;
	}

	/** {@link #require()}, and also rejects an API key — some actions are dashboard-only (docs/ROADMAP.md 07.4). */
	public static MerchantPrincipal requireSession() {
		MerchantPrincipal principal = require();
		if (principal.apiKey()) {
			throw ApiException.of(HttpStatus.FORBIDDEN, "invalid_request_error", "session_required",
					"An API key cannot perform this action; sign in to the dashboard");
		}
		return principal;
	}
}
