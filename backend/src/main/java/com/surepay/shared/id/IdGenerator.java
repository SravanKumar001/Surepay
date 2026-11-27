package com.surepay.shared.id;

import java.security.SecureRandom;

/**
 * Prefixed, random text identifiers (docs/ARCHITECTURE.md section 4): a
 * prefix plus 24 base62 characters from {@link SecureRandom}. Not
 * sequential, so an id leaks no information about row count or order.
 */
public final class IdGenerator {

	private static final char[] ALPHABET =
			"0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray();
	private static final int LENGTH = 24;
	private static final SecureRandom RANDOM = new SecureRandom();

	private IdGenerator() {
	}

	public static String next(String prefix) {
		StringBuilder sb = new StringBuilder(prefix.length() + 1 + LENGTH).append(prefix).append('_');
		for (int i = 0; i < LENGTH; i++) {
			sb.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
		}
		return sb.toString();
	}
}
