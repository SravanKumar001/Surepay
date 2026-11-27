package com.surepay.identity.auth;

import com.surepay.identity.domain.RefreshTokenRow;
import com.surepay.identity.repo.RefreshTokenRepository;
import com.surepay.shared.id.IdGenerator;
import com.surepay.shared.id.SecureToken;
import com.surepay.shared.web.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Refresh tokens rotate on every use and are hashed at rest (the raw token
 * is never stored). Reusing a token already rotated away revokes its whole
 * family — the standard response to a stolen refresh token.
 */
@Component
public class RefreshTokenService {

	public static final Duration TTL = Duration.ofDays(30);

	private final RefreshTokenRepository repository;

	public RefreshTokenService(RefreshTokenRepository repository) {
		this.repository = repository;
	}

	public record Issued(String id, String rawToken, String familyId) {
	}

	/** Starts a new rotation family (login/register). */
	public Issued issue(String merchantId, String userId, String userAgent, String ipAddress) {
		return issue(merchantId, userId, IdGenerator.next("fam"), userAgent, ipAddress);
	}

	private Issued issue(String merchantId, String userId, String familyId, String userAgent, String ipAddress) {
		String id = IdGenerator.next("rt");
		String rawToken = SecureToken.generate(32);
		repository.insert(
				id, merchantId, userId, hash(rawToken), familyId, Instant.now().plus(TTL), userAgent, ipAddress);
		return new Issued(id, rawToken, familyId);
	}

	public record Rotated(Issued issued, String merchantId, String userId) {
	}

	/** Validates {@code rawToken}, revokes it, and issues its replacement in the same family. */
	public Rotated rotate(String rawToken, String userAgent, String ipAddress) {
		RefreshTokenRow row = repository.findByTokenHash(hash(rawToken))
				.orElseThrow(() -> invalid());
		if (row.revokedAt() != null) {
			// Already used: either a replay, or someone else has this token. Kill the chain.
			repository.revokeFamily(row.familyId());
			throw ApiException.of(HttpStatus.UNAUTHORIZED, "invalid_request_error", "refresh_token_reused",
					"This refresh token was already used; sign in again");
		}
		if (!row.isUsable(Instant.now())) {
			throw invalid();
		}
		Issued next = issue(row.merchantId(), row.userId(), row.familyId(), userAgent, ipAddress);
		repository.revoke(row.id(), next.id());
		return new Rotated(next, row.merchantId(), row.userId());
	}

	/** Plain logout: revoke just this token, no family-wide response. */
	public void revoke(String rawToken) {
		repository.findByTokenHash(hash(rawToken)).ifPresent(row -> repository.revoke(row.id(), null));
	}

	private static ApiException invalid() {
		return ApiException.of(HttpStatus.UNAUTHORIZED, "invalid_request_error", "invalid_refresh_token",
				"Sign in again");
	}

	private static String hash(String rawToken) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] bytes = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(bytes);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
