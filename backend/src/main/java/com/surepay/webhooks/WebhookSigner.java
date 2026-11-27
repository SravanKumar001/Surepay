package com.surepay.webhooks;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * {@code SurePay-Signature: t=<unix>,v1=<hex HMAC-SHA256(secret, t + "." +
 * rawBody)>} (docs/ARCHITECTURE.md section 6 "Webhook delivery"). A
 * receiver verifies by recomputing this over the exact bytes it received.
 */
final class WebhookSigner {

	private static final String ALGORITHM = "HmacSHA256";

	private WebhookSigner() {
	}

	static String header(String secret, long unixTimestamp, String rawBody) {
		String signed = unixTimestamp + "." + rawBody;
		try {
			Mac mac = Mac.getInstance(ALGORITHM);
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
			String hex = HexFormat.of().formatHex(mac.doFinal(signed.getBytes(StandardCharsets.UTF_8)));
			return "t=" + unixTimestamp + ",v1=" + hex;
		} catch (NoSuchAlgorithmException | InvalidKeyException e) {
			throw new IllegalStateException(e);
		}
	}
}
