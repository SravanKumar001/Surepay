package com.surepay.identity.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * The three auth cookies (docs/ARCHITECTURE.md section 6 "Security").
 * {@code sp_at} and {@code sp_rt} are HttpOnly; {@code sp_csrf} is not, so
 * the frontend can read it and echo it back as a header (double-submit).
 */
@Component
public class CookieSupport {

	public static final String ACCESS_COOKIE = "sp_at";
	public static final String REFRESH_COOKIE = "sp_rt";
	public static final String CSRF_COOKIE = "sp_csrf";
	public static final String CSRF_HEADER = "X-CSRF-Token";

	private final boolean secure;

	public CookieSupport(@Value("${surepay.cookies.secure:false}") boolean secure) {
		this.secure = secure;
	}

	// Path="/" on every cookie: in production the browser's own URL is
	// "/api/...", nginx strips that prefix before forwarding, so a narrower
	// Path here would describe a prefix the browser never actually uses.
	public void setAuthCookies(HttpServletResponse response, String accessToken, String csrfToken,
			String refreshToken) {
		add(response, ACCESS_COOKIE, accessToken, AccessTokenService.TTL, true);
		add(response, CSRF_COOKIE, csrfToken, AccessTokenService.TTL, false);
		add(response, REFRESH_COOKIE, refreshToken, RefreshTokenService.TTL, true);
	}

	public void clearAuthCookies(HttpServletResponse response) {
		add(response, ACCESS_COOKIE, "", Duration.ZERO, true);
		add(response, CSRF_COOKIE, "", Duration.ZERO, false);
		add(response, REFRESH_COOKIE, "", Duration.ZERO, true);
	}

	public String readCookie(HttpServletRequest request, String name) {
		if (request.getCookies() == null) {
			return null;
		}
		for (var cookie : request.getCookies()) {
			if (cookie.getName().equals(name)) {
				return cookie.getValue();
			}
		}
		return null;
	}

	private void add(HttpServletResponse response, String name, String value, Duration maxAge, boolean httpOnly) {
		ResponseCookie cookie = ResponseCookie.from(name, value)
				.httpOnly(httpOnly)
				.secure(secure)
				.sameSite("Lax")
				.path("/")
				.maxAge(maxAge)
				.build();
		response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
	}
}
