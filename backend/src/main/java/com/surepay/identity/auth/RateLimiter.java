package com.surepay.identity.auth;

import com.surepay.shared.web.ApiException;
import java.time.Duration;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Fixed-window request counter backed by Redis (docs/ARCHITECTURE.md
 * section 6 "Security"). Never guards money: only login, registration and
 * other abuse-prone endpoints.
 */
@Component
public class RateLimiter {

	private final StringRedisTemplate redis;

	public RateLimiter(StringRedisTemplate redis) {
		this.redis = redis;
	}

	/** @return true if this call is within {@code limit} for the current window. */
	public boolean tryConsume(String key, int limit, Duration window) {
		try {
			Long count = redis.opsForValue().increment(key);
			if (count == null) {
				return true;
			}
			if (count == 1L) {
				redis.expire(key, window);
			}
			return count <= limit;
		} catch (DataAccessException e) {
			throw ApiException.of(HttpStatus.SERVICE_UNAVAILABLE, "api_error", "dependency_unavailable",
					"Rate limiting is temporarily unavailable");
		}
	}
}
