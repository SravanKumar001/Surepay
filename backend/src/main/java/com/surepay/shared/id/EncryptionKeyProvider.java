package com.surepay.shared.id;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * AES-256-GCM at the one key configured at {@code surepay.encryption-key}
 * (docs/ARCHITECTURE.md section 6 "Security"), used to encrypt webhook
 * secrets at rest. Never log a plaintext secret or this key.
 */
@Component
public class EncryptionKeyProvider {

	private static final String ALGORITHM = "AES/GCM/NoPadding";
	private static final int NONCE_LENGTH = 12;
	private static final int TAG_LENGTH_BITS = 128;

	private final SecretKeySpec key;
	private final SecureRandom random = new SecureRandom();

	public EncryptionKeyProvider(@Value("${surepay.encryption-key}") String key) {
		this.key = new SecretKeySpec(sha256(key), "AES");
	}

	public record Encrypted(byte[] ciphertext, byte[] nonce) {
	}

	public Encrypted encrypt(String plaintext) {
		try {
			byte[] nonce = new byte[NONCE_LENGTH];
			random.nextBytes(nonce);
			Cipher cipher = Cipher.getInstance(ALGORITHM);
			cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, nonce));
			byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
			return new Encrypted(ciphertext, nonce);
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("Failed to encrypt", e);
		}
	}

	public String decrypt(byte[] ciphertext, byte[] nonce) {
		try {
			Cipher cipher = Cipher.getInstance(ALGORITHM);
			cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, nonce));
			return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("Failed to decrypt", e);
		}
	}

	private static byte[] sha256(String key) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
