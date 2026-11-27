package com.surepay.shared.id;

import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The one HMAC key configured at {@code surepay.hmac-key} (docs/ARCHITECTURE.md
 * section 6), used for idempotency request hashes now and instrument
 * fingerprints from Phase 04. Never log its input or output.
 */
@Component
public class HmacKeyProvider {

	private final byte[] key;

	public HmacKeyProvider(@Value("${surepay.hmac-key}") String key) {
		this.key = key.getBytes(StandardCharsets.UTF_8);
	}

	public String hex(String data) {
		return Hmac.hex(key, data);
	}
}
