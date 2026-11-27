package com.surepay.identity.auth;

import com.surepay.shared.context.MerchantContext;
import com.surepay.shared.context.MerchantPrincipal;
import com.surepay.shared.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Resolves either an {@code Authorization: Bearer sk_test_…} key or the
 * {@code sp_at} cookie into a {@link MerchantPrincipal} for every
 * {@code /v1/**} request. A bearer key never needs CSRF (docs/ARCHITECTURE.md
 * section 6: "API: Authorization: Bearer sk_test_…; no CSRF"); a cookie
 * session enforces the CSRF double-submit check on unsafe methods. The four
 * endpoints that establish or refresh that session are exempt by path: a
 * client calling them is often still carrying a not-yet-expired access
 * cookie from before (an early/proactive refresh, or registering again in
 * the same tab), so exemption can't rely on "no cookie resolved yet".
 */
@Component
public class AuthenticationInterceptor implements HandlerInterceptor {

	private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");
	private static final Set<String> CSRF_EXEMPT_PATHS =
			Set.of("/v1/auth/register", "/v1/auth/login", "/v1/auth/refresh", "/v1/auth/logout");
	private static final String BEARER_PREFIX = "Bearer ";

	private final AccessTokenService accessTokenService;
	private final CookieSupport cookies;
	private final ApiKeyService apiKeys;

	public AuthenticationInterceptor(AccessTokenService accessTokenService, CookieSupport cookies,
			ApiKeyService apiKeys) {
		this.accessTokenService = accessTokenService;
		this.cookies = cookies;
		this.apiKeys = apiKeys;
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		String authorization = request.getHeader("Authorization");
		if (authorization != null && authorization.startsWith(BEARER_PREFIX)) {
			apiKeys.authenticate(authorization.substring(BEARER_PREFIX.length())).ifPresent(MerchantContext::set);
			return true;
		}

		String token = cookies.readCookie(request, CookieSupport.ACCESS_COOKIE);
		if (token == null) {
			return true;
		}
		accessTokenService.validate(token).ifPresent(session -> {
			MerchantContext.set(session.principal());
			boolean unsafe = !SAFE_METHODS.contains(request.getMethod());
			boolean exempt = CSRF_EXEMPT_PATHS.contains(request.getRequestURI());
			if (unsafe && !exempt) {
				String header = request.getHeader(CookieSupport.CSRF_HEADER);
				if (header == null || !header.equals(session.csrfToken())) {
					throw ApiException.of(HttpStatus.FORBIDDEN, "invalid_request_error", "csrf_token_mismatch",
							"Missing or invalid CSRF token");
				}
			}
		});
		return true;
	}

	@Override
	public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
			Exception ex) {
		MerchantContext.clear();
	}
}
