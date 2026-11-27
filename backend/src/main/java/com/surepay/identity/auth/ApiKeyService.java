package com.surepay.identity.auth;

import com.surepay.identity.domain.ApiKeyRow;
import com.surepay.identity.repo.ApiKeyRepository;
import com.surepay.identity.repo.MerchantUserRepository;
import com.surepay.shared.context.MerchantPrincipal;
import com.surepay.shared.id.IdGenerator;
import com.surepay.shared.id.SecureToken;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Bearer secret keys for the API (docs/ARCHITECTURE.md section 6 "Security":
 * {@code Authorization: Bearer sk_test_…}; no CSRF). The raw secret is
 * returned once, at creation, and never stored — only its SHA-256 hash.
 */
@Component
public class ApiKeyService {

	private static final String TOKEN_PREFIX = "sk_test_";

	private final ApiKeyRepository repository;
	private final MerchantUserRepository users;

	public ApiKeyService(ApiKeyRepository repository, MerchantUserRepository users) {
		this.repository = repository;
		this.users = users;
	}

	public record Created(ApiKeyRow row, String rawSecret) {
	}

	public Created create(String merchantId, String name) {
		String rawSecret = TOKEN_PREFIX + SecureToken.generate(24);
		String id = IdGenerator.next("key");
		String prefix = rawSecret.substring(0, TOKEN_PREFIX.length() + 6);
		String last4 = rawSecret.substring(rawSecret.length() - 4);
		repository.insert(id, merchantId, name, hash(rawSecret), prefix, last4);
		ApiKeyRow row = repository.listForMerchant(merchantId).stream()
				.filter(r -> r.id().equals(id))
				.findFirst()
				.orElseThrow();
		return new Created(row, rawSecret);
	}

	/** Resolves a raw bearer token into the merchant and its one user (docs/PRODUCT.md FR-AUTH.4). */
	public Optional<MerchantPrincipal> authenticate(String rawSecret) {
		if (rawSecret == null || !rawSecret.startsWith(TOKEN_PREFIX)) {
			return Optional.empty();
		}
		Optional<ApiKeyRow> key = repository.findActiveBySecretHash(hash(rawSecret));
		if (key.isEmpty()) {
			return Optional.empty();
		}
		repository.touchLastUsed(key.get().id());
		return users.findByMerchantId(key.get().merchantId())
				.map(user -> new MerchantPrincipal(user.merchantId(), user.id(), user.role(), true));
	}

	private static String hash(String rawSecret) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] bytes = digest.digest(rawSecret.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(bytes);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
