package com.surepay.identity.web;

import com.surepay.identity.auth.AccessTokenService;
import com.surepay.identity.auth.AuditLogger;
import com.surepay.identity.auth.AuthService;
import com.surepay.identity.auth.CookieSupport;
import com.surepay.identity.auth.RateLimiter;
import com.surepay.identity.auth.RefreshTokenService;
import com.surepay.identity.repo.MerchantUserRepository;
import com.surepay.shared.context.MerchantContext;
import com.surepay.shared.context.MerchantPrincipal;
import com.surepay.shared.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/auth")
public class AuthController {

	private final AuthService authService;
	private final AccessTokenService accessTokens;
	private final RefreshTokenService refreshTokens;
	private final CookieSupport cookies;
	private final RateLimiter rateLimiter;
	private final AuditLogger auditLog;
	private final MerchantUserRepository users;

	public AuthController(AuthService authService, AccessTokenService accessTokens,
			RefreshTokenService refreshTokens, CookieSupport cookies, RateLimiter rateLimiter,
			AuditLogger auditLog, MerchantUserRepository users) {
		this.authService = authService;
		this.accessTokens = accessTokens;
		this.refreshTokens = refreshTokens;
		this.cookies = cookies;
		this.rateLimiter = rateLimiter;
		this.auditLog = auditLog;
		this.users = users;
	}

	@PostMapping("/register")
	public MeResponse register(@Valid @RequestBody RegisterRequest body, HttpServletRequest request,
			HttpServletResponse response) {
		String ip = clientIp(request);
		rateLimit("register:ip:" + ip, 5, Duration.ofHours(1));

		AuthService.Registered result =
				authService.register(body.businessName(), body.email(), body.password(), ip, userAgent(request));
		issueCookies(result.principal(), result.refreshToken(), response);
		return toMe(result.principal(), body.email());
	}

	@PostMapping("/login")
	public MeResponse login(@Valid @RequestBody LoginRequest body, HttpServletRequest request,
			HttpServletResponse response) {
		String ip = clientIp(request);
		rateLimit("login:ip:" + ip, 20, Duration.ofMinutes(15));
		rateLimit("login:email:" + body.email().toLowerCase(), 5, Duration.ofMinutes(15));

		AuthService.LoggedIn result = authService.login(body.email(), body.password(), ip, userAgent(request))
				.orElseThrow(() -> ApiException.of(HttpStatus.UNAUTHORIZED, "invalid_request_error",
						"invalid_credentials", "Incorrect email or password"));
		issueCookies(result.principal(), result.refreshToken(), response);
		return toMe(result.principal(), body.email());
	}

	@PostMapping("/refresh")
	public ResponseEntity<Void> refresh(HttpServletRequest request, HttpServletResponse response) {
		String rawRefreshToken = cookies.readCookie(request, CookieSupport.REFRESH_COOKIE);
		if (rawRefreshToken == null) {
			throw ApiException.of(HttpStatus.UNAUTHORIZED, "invalid_request_error", "invalid_refresh_token",
					"Sign in again");
		}
		RefreshTokenService.Rotated rotated = refreshTokens.rotate(rawRefreshToken, userAgent(request),
				clientIp(request));
		// Role can change only by a later phase's admin action; re-read is cheap and always correct.
		MerchantPrincipal principal = new MerchantPrincipal(rotated.merchantId(), rotated.userId(), "owner", false);
		AccessTokenService.Issued accessToken = accessTokens.issue(principal);
		cookies.setAuthCookies(response, accessToken.token(), accessToken.csrfToken(), rotated.issued().rawToken());
		auditLog.log(rotated.merchantId(), rotated.userId(), AuditLogger.TOKEN_REFRESHED, clientIp(request),
				userAgent(request));
		return ResponseEntity.noContent().build();
	}

	@PostMapping("/logout")
	public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
		MerchantPrincipal principal = MerchantContext.get();
		String accessToken = cookies.readCookie(request, CookieSupport.ACCESS_COOKIE);
		String refreshToken = cookies.readCookie(request, CookieSupport.REFRESH_COOKIE);
		if (accessToken != null) {
			accessTokens.revoke(accessToken);
		}
		if (refreshToken != null) {
			refreshTokens.revoke(refreshToken);
		}
		cookies.clearAuthCookies(response);
		if (principal != null) {
			auditLog.log(principal.merchantId(), principal.userId(), AuditLogger.LOGGED_OUT, clientIp(request),
					userAgent(request));
		}
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/me")
	public MeResponse me() {
		MerchantPrincipal principal = MerchantContext.require();
		String email = users.findById(principal.userId()).map(u -> u.email()).orElse(null);
		return new MeResponse(principal.userId(), principal.merchantId(), email, principal.role());
	}

	private void issueCookies(MerchantPrincipal principal, RefreshTokenService.Issued refreshToken,
			HttpServletResponse response) {
		AccessTokenService.Issued accessToken = accessTokens.issue(principal);
		cookies.setAuthCookies(response, accessToken.token(), accessToken.csrfToken(), refreshToken.rawToken());
	}

	private void rateLimit(String key, int limit, Duration window) {
		if (!rateLimiter.tryConsume("ratelimit:" + key, limit, window)) {
			throw ApiException.of(HttpStatus.TOO_MANY_REQUESTS, "invalid_request_error", "too_many_attempts",
					"Too many attempts; try again later");
		}
	}

	private static MeResponse toMe(MerchantPrincipal principal, String email) {
		return new MeResponse(principal.userId(), principal.merchantId(), email, principal.role());
	}

	private static String clientIp(HttpServletRequest request) {
		return request.getRemoteAddr();
	}

	private static String userAgent(HttpServletRequest request) {
		String ua = request.getHeader("User-Agent");
		return ua == null ? null : ua.substring(0, Math.min(ua.length(), 512));
	}
}
