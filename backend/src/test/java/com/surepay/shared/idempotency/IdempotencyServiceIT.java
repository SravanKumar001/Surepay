package com.surepay.shared.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.surepay.TestcontainersConfiguration;
import com.surepay.shared.id.IdGenerator;
import com.surepay.shared.web.ApiException;
import tools.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The shared idempotency component on its own (docs/ROADMAP.md 03.5):
 * no endpoint uses it yet (payments arrives in Phase 04), so it is driven
 * directly.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class IdempotencyServiceIT {

	@Autowired
	private IdempotencyService idempotency;

	@Autowired
	private JdbcClient jdbc;

	private final ObjectMapper json = new ObjectMapper();

	private String newMerchant() {
		String id = IdGenerator.next("mer");
		jdbc.sql("insert into merchants (id, name) values (:id, 'Idempotency Test Merchant')")
				.param("id", id)
				.update();
		return id;
	}

	@Test
	void concurrentDuplicatesProduceOneEffectAndIdenticalResponses() throws Exception {
		String merchantId = newMerchant();
		AtomicInteger runs = new AtomicInteger();

		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			List<Future<IdempotencyOutcome>> futures = List.of(
					pool.submit(() -> run(merchantId, runs)),
					pool.submit(() -> run(merchantId, runs)));
			IdempotencyOutcome first = futures.get(0).get(10, TimeUnit.SECONDS);
			IdempotencyOutcome second = futures.get(1).get(10, TimeUnit.SECONDS);

			assertThat(runs.get()).isEqualTo(1);
			// Round-tripped through a jsonb column, so compare parsed trees, not raw text
			// (Postgres reformats jsonb on the way back out, e.g. a space after ':').
			assertThat(json.readTree(first.bodyJson())).isEqualTo(json.readTree(second.bodyJson()));
			assertThat(first.status()).isEqualTo(second.status());
			assertThat(List.of(first.replayed(), second.replayed())).containsExactlyInAnyOrder(true, false);
		} finally {
			pool.shutdown();
		}
	}

	private IdempotencyOutcome run(String merchantId, AtomicInteger runs) {
		return idempotency.execute(merchantId, "api", "concurrent-key", "POST", "/v1/payments", "{\"amount\":100}",
				() -> {
					int n = runs.incrementAndGet();
					try {
						Thread.sleep(200);
					} catch (InterruptedException e) {
						Thread.currentThread().interrupt();
					}
					return new IdempotencyOutcome(200, "{\"run\":" + n + "}");
				});
	}

	@Test
	void sameKeyWithADifferentBodyIsRejected() {
		String merchantId = newMerchant();
		idempotency.execute(merchantId, "api", "reuse-key", "POST", "/v1/payments", "{\"amount\":100}",
				() -> new IdempotencyOutcome(200, "{\"ok\":true}"));

		assertThatThrownBy(() -> idempotency.execute(merchantId, "api", "reuse-key", "POST", "/v1/payments",
				"{\"amount\":200}", () -> new IdempotencyOutcome(200, "{\"ok\":true}")))
				.isInstanceOf(ApiException.class)
				.satisfies(ex -> {
					ApiException apiEx = (ApiException) ex;
					assertThat(apiEx.status()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
					assertThat(apiEx.code()).isEqualTo("idempotency_key_reuse");
				});
	}

	@Test
	void aRolledBackActionLeavesTheKeyUsable() {
		String merchantId = newMerchant();

		assertThatThrownBy(() -> idempotency.execute(merchantId, "api", "rollback-key", "POST", "/v1/payments",
				"{\"amount\":100}", () -> {
					throw new IllegalStateException("simulated failure mid-action");
				})).isInstanceOf(IllegalStateException.class);

		IdempotencyOutcome retry = idempotency.execute(merchantId, "api", "rollback-key", "POST", "/v1/payments",
				"{\"amount\":100}", () -> new IdempotencyOutcome(200, "{\"ok\":true}"));
		assertThat(retry.replayed()).isFalse();
		assertThat(retry.bodyJson()).isEqualTo("{\"ok\":true}");
	}
}
