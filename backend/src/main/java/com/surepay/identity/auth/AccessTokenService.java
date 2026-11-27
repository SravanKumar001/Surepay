package com.surepay.identity.auth;

import tools.jackson.databind.ObjectMapper;
import com.surepay.shared.context.MerchantPrincipal;
import com.surepay.shared.id.SecureToken;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Access tokens live only in Redis, keyed by the opaque token itself, so
 * logout revokes one immediately and an unused one simply expires — no
 * durable record is needed for a token this short-lived.
 */
@Component
public class AccessTokenService {

	public static final Duration TTL = Duration.ofMinutes(15);
	private static final String KEY_PREFIX = "auth:at:";

	private final StringRedisTemplate redis;
	private final ObjectMapper objectMapper;

	public AccessTokenService(StringRedisTemplate redis, ObjectMapper objectMapper) {
		this.redis = redis;
		this.objectMapper = objectMapper;
	}

	public record Issued(String token, String csrfToken) {
	}

	public record Session(MerchantPrincipal principal, String csrfToken) {
	}

	public Issued issue(MerchantPrincipal principal) {
		String token = SecureToken.generate(32);
		String csrfToken = SecureToken.generate(32);
		try {
			String json = objectMapper.writeValueAsString(Map.of(
					"merchantId", principal.merchantId(),
					"userId", principal.userId(),
					"role", principal.role(),
					"csrf", csrfToken));
			redis.opsForValue().set(KEY_PREFIX + token, json, TTL);
		} catch (Exception e) {
			throw new IllegalStateException("Failed to issue access token", e);
		}
		return new Issued(token, csrfToken);
	}

	@SuppressWarnings("unchecked")
	public Optional<Session> validate(String token) {
		String json = redis.opsForValue().get(KEY_PREFIX + token);
		if (json == null) {
			return Optional.empty();
		}
		try {
			Map<String, String> data = objectMapper.readValue(json, Map.class);
			MerchantPrincipal principal =
					new MerchantPrincipal(data.get("merchantId"), data.get("userId"), data.get("role"), false);
			return Optional.of(new Session(principal, data.get("csrf")));
		} catch (Exception e) {
			return Optional.empty();
		}
	}

	public void revoke(String token) {
		redis.delete(KEY_PREFIX + token);
	}
}
