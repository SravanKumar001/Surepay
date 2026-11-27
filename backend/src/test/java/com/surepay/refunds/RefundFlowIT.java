package com.surepay.refunds;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.surepay.TestcontainersConfiguration;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * Drives refunds over real HTTP (docs/ROADMAP.md Phase 06): full and partial
 * refunds, the amount-never-exceeded guarantee under concurrency, ledger
 * balance (including negative), idempotent replay, and merchant isolation.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class RefundFlowIT {

	@LocalServerPort
	private int port;

	@Autowired
	private org.springframework.data.redis.core.StringRedisTemplate redis;

	@Autowired
	private org.springframework.jdbc.core.simple.JdbcClient jdbc;

	private final ObjectMapper json = new ObjectMapper();
	private String base;

	@BeforeEach
	void setUp() {
		redis.getConnectionFactory().getConnection().serverCommands().flushAll();
		base = "http://localhost:" + port;
	}

	private record Session(HttpClient client, String merchantId, String csrf) {
	}

	private Session registerMerchant(String email) throws Exception {
		HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
		HttpResponse<String> response = client.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/auth/register"))
						.header("Content-Type", "application/json")
						.POST(BodyPublishers.ofString(json.writeValueAsString(
								Map.of("business_name", "Refunds Co " + email, "email", email,
										"password", "correct-password-1"))))
						.build(),
				BodyHandlers.ofString());
		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode me = json.readTree(response.body());
		String csrf = ((CookieManager) client.cookieHandler().orElseThrow()).getCookieStore().getCookies().stream()
				.filter(c -> c.getName().equals("sp_csrf")).findFirst().map(HttpCookie::getValue).orElseThrow();
		return new Session(client, me.get("merchant_id").stringValue(), csrf);
	}

	private HttpResponse<String> post(HttpClient client, String path, String csrf, String idempotencyKey,
			Map<String, ?> body) throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
				.header("Content-Type", "application/json")
				.header("Idempotency-Key", idempotencyKey)
				.header("X-CSRF-Token", csrf)
				.POST(BodyPublishers.ofString(json.writeValueAsString(body)));
		return client.send(builder.build(), BodyHandlers.ofString());
	}

	private HttpResponse<String> get(HttpClient client, String path) throws Exception {
		return client.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(), BodyHandlers.ofString());
	}

	private String createSucceededPayment(Session s, long amount) throws Exception {
		HttpResponse<String> created = post(s.client(), "/v1/payments", s.csrf(), UUID.randomUUID().toString(),
				Map.of("amount", amount, "description", "Order 1042"));
		assertThat(created.statusCode()).isEqualTo(200);
		String paymentId = json.readTree(created.body()).get("id").stringValue();

		HttpResponse<String> confirm = post(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
				UUID.randomUUID().toString(),
				Map.of("method", "card", "card",
						Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")));
		assertThat(confirm.statusCode()).isEqualTo(200);
		assertThat(json.readTree(confirm.body()).get("status").stringValue()).isEqualTo("succeeded");
		return paymentId;
	}

	@Test
	void fullRefundZerosOutTheRemainingAmountAndCanLeaveTheBalanceNegative() throws Exception {
		Session s = registerMerchant("refund-full@example.com");
		String paymentId = createSucceededPayment(s, 10_000); // fee 200, net 9_800

		JsonNode balanceBefore = json.readTree(get(s.client(), "/v1/balance").body());
		assertThat(balanceBefore.get("amount").longValue()).isEqualTo(9_800);

		HttpResponse<String> refund = post(s.client(), "/v1/refunds", s.csrf(), UUID.randomUUID().toString(),
				Map.of("payment_id", paymentId));
		assertThat(refund.statusCode()).isEqualTo(200);
		JsonNode refundBody = json.readTree(refund.body());
		assertThat(refundBody.get("amount").longValue()).isEqualTo(10_000);
		assertThat(refundBody.get("status").stringValue()).isEqualTo("succeeded");

		JsonNode payment = json.readTree(get(s.client(), "/v1/payments/" + paymentId).body());
		assertThat(payment.get("amount_refunded").longValue()).isEqualTo(10_000);
		assertThat(payment.get("status").stringValue()).isEqualTo("succeeded"); // refund never changes status

		// The fee was never returned, so the merchant now owes the processor that fee.
		JsonNode balanceAfter = json.readTree(get(s.client(), "/v1/balance").body());
		assertThat(balanceAfter.get("amount").longValue()).isEqualTo(-200);
	}

	@Test
	void multiplePartialRefundsSumCorrectlyAndCannotExceedThePaidAmount() throws Exception {
		Session s = registerMerchant("refund-partial@example.com");
		String paymentId = createSucceededPayment(s, 10_000);

		HttpResponse<String> first = post(s.client(), "/v1/refunds", s.csrf(), UUID.randomUUID().toString(),
				Map.of("payment_id", paymentId, "amount", 4_000));
		assertThat(first.statusCode()).isEqualTo(200);
		HttpResponse<String> second = post(s.client(), "/v1/refunds", s.csrf(), UUID.randomUUID().toString(),
				Map.of("payment_id", paymentId, "amount", 4_000));
		assertThat(second.statusCode()).isEqualTo(200);

		HttpResponse<String> tooMuch = post(s.client(), "/v1/refunds", s.csrf(), UUID.randomUUID().toString(),
				Map.of("payment_id", paymentId, "amount", 3_000));
		assertThat(tooMuch.statusCode()).isEqualTo(422);
		assertThat(tooMuch.body()).contains("amount_exceeds_refundable");

		HttpResponse<String> exact = post(s.client(), "/v1/refunds", s.csrf(), UUID.randomUUID().toString(),
				Map.of("payment_id", paymentId, "amount", 2_000));
		assertThat(exact.statusCode()).isEqualTo(200);

		JsonNode payment = json.readTree(get(s.client(), "/v1/payments/" + paymentId).body());
		assertThat(payment.get("amount_refunded").longValue()).isEqualTo(10_000);

		JsonNode refunds = json.readTree(get(s.client(), "/v1/refunds?payment_id=" + paymentId).body());
		assertThat(refunds.get("data")).hasSize(3);
	}

	@Test
	void concurrentRefundsNeverExceedThePaidAmount() throws Exception {
		Session s = registerMerchant("refund-concurrent@example.com");
		String paymentId = createSucceededPayment(s, 10_000);

		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			List<Future<HttpResponse<String>>> futures = List.of(
					pool.submit(() -> post(s.client(), "/v1/refunds", s.csrf(), UUID.randomUUID().toString(),
							Map.of("payment_id", paymentId, "amount", 6_000))),
					pool.submit(() -> post(s.client(), "/v1/refunds", s.csrf(), UUID.randomUUID().toString(),
							Map.of("payment_id", paymentId, "amount", 6_000))));
			int first = futures.get(0).get(10, TimeUnit.SECONDS).statusCode();
			int second = futures.get(1).get(10, TimeUnit.SECONDS).statusCode();
			assertThat(List.of(first, second)).containsExactlyInAnyOrder(200, 422);
		} finally {
			pool.shutdown();
		}

		JsonNode payment = json.readTree(get(s.client(), "/v1/payments/" + paymentId).body());
		assertThat(payment.get("amount_refunded").longValue()).isEqualTo(6_000);
		JsonNode refunds = json.readTree(get(s.client(), "/v1/refunds?payment_id=" + paymentId).body());
		assertThat(refunds.get("data")).hasSize(1);
	}

	@Test
	void eachRefundPostsOneBalancedLedgerTransaction() throws Exception {
		Session s = registerMerchant("refund-ledger@example.com");
		String paymentId = createSucceededPayment(s, 10_000);
		post(s.client(), "/v1/refunds", s.csrf(), UUID.randomUUID().toString(),
				Map.of("payment_id", paymentId, "amount", 3_000));

		JsonNode history = json.readTree(get(s.client(), "/v1/ledger/transactions?payment_id=" + paymentId).body());
		assertThat(history.get("data")).hasSize(2); // one for the payment, one for the refund
		JsonNode refundTx = history.get("data").get(0).get("source_type").stringValue().equals("refund")
				? history.get("data").get(0)
				: history.get("data").get(1);
		assertThat(refundTx.get("source_type").stringValue()).isEqualTo("refund");
		long debits = 0;
		long credits = 0;
		for (JsonNode entry : refundTx.get("entries")) {
			if (entry.get("direction").stringValue().equals("debit")) {
				debits += entry.get("amount").longValue();
			} else {
				credits += entry.get("amount").longValue();
			}
		}
		assertThat(debits).isEqualTo(credits).isEqualTo(3_000);
	}

	@Test
	void replayedRefundRequestCreatesOneRefund() throws Exception {
		Session s = registerMerchant("refund-idempotent@example.com");
		String paymentId = createSucceededPayment(s, 10_000);
		String key = UUID.randomUUID().toString();

		HttpResponse<String> first = post(s.client(), "/v1/refunds", s.csrf(), key,
				Map.of("payment_id", paymentId, "amount", 4_000));
		HttpResponse<String> replay = post(s.client(), "/v1/refunds", s.csrf(), key,
				Map.of("payment_id", paymentId, "amount", 4_000));
		assertThat(replay.headers().firstValue("Idempotent-Replayed")).contains("true");
		assertThat(json.readTree(replay.body())).isEqualTo(json.readTree(first.body()));

		JsonNode payment = json.readTree(get(s.client(), "/v1/payments/" + paymentId).body());
		assertThat(payment.get("amount_refunded").longValue()).isEqualTo(4_000);
		long refundRows = jdbc.sql("select count(*) from refunds where payment_id = :id")
				.param("id", paymentId).query(Long.class).single();
		assertThat(refundRows).isEqualTo(1);
	}

	@Test
	void onlyASucceededPaymentCanBeRefunded() throws Exception {
		Session s = registerMerchant("refund-unconfirmed@example.com");
		HttpResponse<String> created = post(s.client(), "/v1/payments", s.csrf(), UUID.randomUUID().toString(),
				Map.of("amount", 5_000, "description", "Order 1"));
		String paymentId = json.readTree(created.body()).get("id").stringValue();

		HttpResponse<String> refund = post(s.client(), "/v1/refunds", s.csrf(), UUID.randomUUID().toString(),
				Map.of("payment_id", paymentId));
		assertThat(refund.statusCode()).isEqualTo(409);
		assertThat(refund.body()).contains("invalid_state_transition");
	}

	@Test
	void merchantIsolationOnRefunds() throws Exception {
		Session a = registerMerchant("refundsA@example.com");
		Session b = registerMerchant("refundsB@example.com");
		String paymentId = createSucceededPayment(a, 5_000);

		HttpResponse<String> crossRefund = post(b.client(), "/v1/refunds", b.csrf(), UUID.randomUUID().toString(),
				Map.of("payment_id", paymentId));
		assertThat(crossRefund.statusCode()).isEqualTo(404);

		HttpResponse<String> ownRefund = post(a.client(), "/v1/refunds", a.csrf(), UUID.randomUUID().toString(),
				Map.of("payment_id", paymentId));
		assertThat(ownRefund.statusCode()).isEqualTo(200);
		String refundId = json.readTree(ownRefund.body()).get("id").stringValue();

		assertThat(get(b.client(), "/v1/refunds/" + refundId).statusCode()).isEqualTo(404);
		JsonNode listB = json.readTree(get(b.client(), "/v1/refunds").body());
		assertThat(listB.get("data")).isEmpty();
	}
}
