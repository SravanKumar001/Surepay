package com.surepay.identity.auth;

import com.surepay.identity.Role;
import com.surepay.identity.domain.MerchantUserRow;
import com.surepay.identity.repo.MerchantRepository;
import com.surepay.identity.repo.MerchantUserRepository;
import com.surepay.shared.context.MerchantPrincipal;
import com.surepay.shared.id.IdGenerator;
import com.surepay.shared.web.ApiException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Orchestrates registration and login against the identity tables. */
@Service
public class AuthService {

	private final MerchantRepository merchants;
	private final MerchantUserRepository users;
	private final PasswordHasher passwordHasher;
	private final RefreshTokenService refreshTokens;
	private final AuditLogger auditLog;

	public AuthService(MerchantRepository merchants, MerchantUserRepository users, PasswordHasher passwordHasher,
			RefreshTokenService refreshTokens, AuditLogger auditLog) {
		this.merchants = merchants;
		this.users = users;
		this.passwordHasher = passwordHasher;
		this.refreshTokens = refreshTokens;
		this.auditLog = auditLog;
	}

	public record Registered(MerchantPrincipal principal, RefreshTokenService.Issued refreshToken) {
	}

	@Transactional
	public Registered register(String businessName, String email, String password, String ipAddress,
			String userAgent) {
		validatePassword(password);
		if (users.existsByEmail(email)) {
			throw ApiException.of(HttpStatus.CONFLICT, "invalid_request_error", "email_already_registered",
					"An account with this email already exists", "email");
		}
		String merchantId = IdGenerator.next("mer");
		merchants.insert(merchantId, businessName);
		String userId = IdGenerator.next("usr");
		users.insert(userId, merchantId, email, passwordHasher.hash(password), Role.OWNER.value());
		auditLog.log(merchantId, userId, AuditLogger.REGISTERED, ipAddress, userAgent);

		RefreshTokenService.Issued refreshToken = refreshTokens.issue(merchantId, userId, userAgent, ipAddress);
		return new Registered(new MerchantPrincipal(merchantId, userId, Role.OWNER.value(), false), refreshToken);
	}

	public record LoggedIn(MerchantPrincipal principal, RefreshTokenService.Issued refreshToken) {
	}

	/** Empty means invalid credentials; the caller must not say which part was wrong. */
	@Transactional
	public Optional<LoggedIn> login(String email, String password, String ipAddress, String userAgent) {
		Optional<MerchantUserRow> userRow = users.findByEmail(email);
		if (userRow.isEmpty() || !passwordHasher.matches(password, userRow.get().passwordHash())) {
			userRow.ifPresent(row -> auditLog.log(row.merchantId(), row.id(), AuditLogger.LOGIN_FAILED, ipAddress,
					userAgent));
			return Optional.empty();
		}
		MerchantUserRow row = userRow.get();
		auditLog.log(row.merchantId(), row.id(), AuditLogger.LOGIN_SUCCEEDED, ipAddress, userAgent);
		RefreshTokenService.Issued refreshToken = refreshTokens.issue(row.merchantId(), row.id(), userAgent,
				ipAddress);
		return Optional.of(
				new LoggedIn(new MerchantPrincipal(row.merchantId(), row.id(), row.role(), false), refreshToken));
	}

	/** 12-72 UTF-8 bytes (docs/PRODUCT.md FR-AUTH.1); BCrypt itself also caps input at 72 bytes. */
	private void validatePassword(String password) {
		int len = password.getBytes(StandardCharsets.UTF_8).length;
		if (len < 12 || len > 72) {
			throw ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "validation_error",
					"Password must be 12 to 72 bytes", "password");
		}
	}
}
