package com.surepay.shared.idempotency;

import com.surepay.shared.id.HmacKeyProvider;
import com.surepay.shared.web.ApiException;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Safe retries for money-moving requests (docs/ARCHITECTURE.md section 6
 * "Idempotency"; docs/PRODUCT.md NFR-2). The caller's {@code action} and the
 * idempotency-key row commit or roll back together: a failed action leaves
 * no stored response, so a retry with the same key runs again rather than
 * replaying a failure that never happened (docs/ROADMAP.md 03.5).
 */
@Service
public class IdempotencyService {

	private static final Duration TTL = Duration.ofHours(24);
	private static final Duration LOCK_WAIT = Duration.ofSeconds(5);

	private final IdempotencyRepository repository;
	private final HmacKeyProvider hmac;

	public IdempotencyService(IdempotencyRepository repository, HmacKeyProvider hmac) {
		this.repository = repository;
		this.hmac = hmac;
	}

	@Transactional
	public IdempotencyOutcome execute(String merchantId, String scope, String key, String method, String path,
			String body, Supplier<IdempotencyOutcome> action) {
		if (key == null || key.isEmpty() || key.length() > 255) {
			throw ApiException.of(HttpStatus.BAD_REQUEST, "invalid_request_error", "invalid_idempotency_key",
					"Idempotency-Key must be 1 to 255 characters", "idempotency_key");
		}
		String requestHash = hmac.hex(method + "\n" + path + "\n" + body);
		boolean inserted = tryInsert(merchantId, scope, key, requestHash);
		if (inserted) {
			IdempotencyOutcome result = action.get();
			repository.storeResponse(merchantId, scope, key, result.status(), result.bodyJson());
			return result;
		}

		IdempotencyKeyRow existing = repository.find(merchantId, scope, key)
				.orElseThrow(() -> new IllegalStateException("idempotency key row disappeared: " + key));
		if (!existing.requestHash().equals(requestHash)) {
			throw ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "idempotency_key_reuse",
					"This idempotency key was already used with a different request", "idempotency_key");
		}
		if (existing.responseStatus() == null) {
			throw ApiException.of(HttpStatus.CONFLICT, "invalid_request_error", "request_in_progress",
					"Another request with this idempotency key is still in progress");
		}
		return new IdempotencyOutcome(existing.responseStatus(), existing.responseBodyJson(), true);
	}

	private boolean tryInsert(String merchantId, String scope, String key, String requestHash) {
		repository.setLockTimeout(LOCK_WAIT);
		try {
			return repository.tryInsert(merchantId, scope, key, requestHash, Instant.now().plus(TTL));
		} catch (DataAccessException ex) {
			if (ex.getMostSpecificCause() instanceof SQLException sqlEx && "55P03".equals(sqlEx.getSQLState())) {
				throw ApiException.of(HttpStatus.CONFLICT, "invalid_request_error", "request_in_progress",
						"Another request with this idempotency key is still in progress");
			}
			throw ex;
		}
	}
}
