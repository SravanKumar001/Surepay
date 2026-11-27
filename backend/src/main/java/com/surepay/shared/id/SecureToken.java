package com.surepay.shared.id;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * High-entropy opaque tokens (access/refresh tokens now; API keys and
 * webhook secrets in later phases) — distinct from {@link IdGenerator},
 * whose ids are identifiers, not secrets.
 */
public final class SecureToken {

	private static final SecureRandom RANDOM = new SecureRandom();
	private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

	private SecureToken() {
	}

	/** A URL-safe random token with {@code bytes} bytes of entropy. */
	public static String generate(int bytes) {
		byte[] buffer = new byte[bytes];
		RANDOM.nextBytes(buffer);
		return ENCODER.encodeToString(buffer);
	}
}
