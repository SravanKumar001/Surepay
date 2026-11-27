package com.surepay.payments;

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
 * Drives the payment engine over real HTTP (docs/ROADMAP.md Phase 04):
 * create, confirm (card and UPI), cancel, idempotency, concurrency,
 * merchant isolation, fee/ledger reconciliation, filters and export.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class PaymentFlowIT {

	@LocalServerPort
	private int port;

	@Autowired
	private PaymentService paymentService;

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
								Map.of("business_name", "Payments Co " + email, "email", email,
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

	private String createPayment(Session s, long amount) throws Exception {
		HttpResponse<String> response = post(s.client(), "/v1/payments", s.csrf(), UUID.randomUUID().toString(),
				Map.of("amount", amount, "description", "Order 1042"));
		assertThat(response.statusCode()).isEqualTo(200);
		return json.readTree(response.body()).get("id").stringValue();
	}

	@Test
	void successfulCardPaymentPostsALedgerEntryWithTheFeeDeducted() throws Exception {
		Session s = registerMerchant("card-success@example.com");
		String paymentId = createPayment(s, 10_000);

		HttpResponse<String> confirm = post(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
				UUID.randomUUID().toString(),
				Map.of("method", "card", "card",
						Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")));
		assertThat(confirm.statusCode()).isEqualTo(200);
		JsonNode body = json.readTree(confirm.body());
		assertThat(body.get("status").stringValue()).isEqualTo("succeeded");
		assertThat(body.get("fee_amount").longValue()).isEqualTo(200); // 2.00% default card fee
		assertThat(body.get("net_amount").longValue()).isEqualTo(9_800);
		assertThat(body.get("latest_attempt").get("card").get("brand").stringValue()).isEqualTo("visa");

		JsonNode balance = json.readTree(get(s.client(), "/v1/balance").body());
		assertThat(balance.get("amount").longValue()).isEqualTo(9_800);

		// docs/ROADMAP.md 04.2: no PAN or CVC in the database, only brand and last4.
		long rowsWithFullPan = jdbc.sql("select count(*) from payment_attempts where payment_id = :id "
						+ "and (card_last4 = '4242424242424242' or card_brand like '%4242424242424242%')")
				.param("id", paymentId).query(Long.class).single();
		assertThat(rowsWithFullPan).isZero();
		String storedLast4 = jdbc.sql("select card_last4 from payment_attempts where payment_id = :id")
				.param("id", paymentId).query(String.class).single();
		assertThat(storedLast4).isEqualTo("4242").hasSize(4);
	}

	@Test
	void failedCardAttemptLeavesThePaymentOpenForAnotherAttempt() throws Exception {
		Session s = registerMerchant("card-decline@example.com");
		String paymentId = createPayment(s, 5_000);

		HttpResponse<String> declined = post(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
				UUID.randomUUID().toString(),
				Map.of("method", "card", "card",
						Map.of("number", "4000000000000002", "exp_month", 12, "exp_year", 2099, "cvc", "123")));
		assertThat(declined.statusCode()).isEqualTo(200);
		JsonNode declinedBody = json.readTree(declined.body());
		assertThat(declinedBody.get("status").stringValue()).isEqualTo("requires_payment_method");
		assertThat(declinedBody.get("latest_attempt").get("status").stringValue()).isEqualTo("failed");
		assertThat(declinedBody.get("latest_attempt").get("failure_code").stringValue())
				.isEqualTo("card_declined");

		HttpResponse<String> retried = post(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
				UUID.randomUUID().toString(),
				Map.of("method", "card", "card",
						Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")));
		assertThat(json.readTree(retried.body()).get("status").stringValue()).isEqualTo("succeeded");
	}

	@Test
	void otherCardAndUpiInstrumentsAreRejected() throws Exception {
		Session s = registerMerchant("invalid-instrument@example.com");
		String paymentId = createPayment(s, 5_000);

		HttpResponse<String> badCard = post(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
				UUID.randomUUID().toString(),
				Map.of("method", "card", "card",
						Map.of("number", "4111111111111111", "exp_month", 12, "exp_year", 2099, "cvc", "123")));
		assertThat(badCard.statusCode()).isEqualTo(422);
		assertThat(badCard.body()).contains("invalid_test_instrument");

		String otherPaymentId = createPayment(s, 5_000);
		HttpResponse<String> badUpi = post(s.client(), "/v1/payments/" + otherPaymentId + "/confirm", s.csrf(),
				UUID.randomUUID().toString(), Map.of("method", "upi", "upi", Map.of("vpa", "nobody@elsewhere")));
		assertThat(badUpi.statusCode()).isEqualTo(422);
		assertThat(badUpi.body()).contains("invalid_test_instrument");
	}

	@Test
	void illegalStateTransitionsAreRejected() throws Exception {
		Session s = registerMerchant("illegal-transition@example.com");
		String paymentId = createPayment(s, 5_000);
		HttpResponse<String> confirm = post(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
				UUID.randomUUID().toString(),
				Map.of("method", "card", "card",
						Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")));
		assertThat(confirm.statusCode()).isEqualTo(200);

		HttpResponse<String> confirmAgain = post(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
				UUID.randomUUID().toString(),
				Map.of("method", "card", "card",
						Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")));
		assertThat(confirmAgain.statusCode()).isEqualTo(409);

		HttpResponse<String> cancelSucceeded =
				post(s.client(), "/v1/payments/" + paymentId + "/cancel", s.csrf(), UUID.randomUUID().toString(),
						Map.of());
		assertThat(cancelSucceeded.statusCode()).isEqualTo(409);
	}

	@Test
	void replayedCreateReturnsTheSameResponseAndDifferentBodyWithSameKeyIsRejected() throws Exception {
		Session s = registerMerchant("idempotent-create@example.com");
		String key = UUID.randomUUID().toString();

		HttpResponse<String> first = post(s.client(), "/v1/payments", s.csrf(), key,
				Map.of("amount", 5_000, "description", "Order A"));
		HttpResponse<String> replay = post(s.client(), "/v1/payments", s.csrf(), key,
				Map.of("amount", 5_000, "description", "Order A"));
		assertThat(replay.headers().firstValue("Idempotent-Replayed")).contains("true");
		// Round-tripped through a jsonb column, so compare parsed trees, not raw text
		// (Postgres reformats jsonb on the way back out, e.g. a space after ':').
		assertThat(json.readTree(replay.body())).isEqualTo(json.readTree(first.body()));

		HttpResponse<String> differentBody = post(s.client(), "/v1/payments", s.csrf(), key,
				Map.of("amount", 6_000, "description", "Order A"));
		assertThat(differentBody.statusCode()).isEqualTo(422);
		assertThat(differentBody.body()).contains("idempotency_key_reuse");
	}

	@Test
	void concurrentConfirmsYieldAtMostOneSuccessfulAttemptAndOneLedgerPosting() throws Exception {
		Session s = registerMerchant("concurrent-confirm@example.com");
		String paymentId = createPayment(s, 10_000);

		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			List<Future<HttpResponse<String>>> futures = List.of(
					pool.submit(() -> post(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
							UUID.randomUUID().toString(),
							Map.of("method", "card", "card", Map.of("number", "4242424242424242", "exp_month", 12,
									"exp_year", 2099, "cvc", "123")))),
					pool.submit(() -> post(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
							UUID.randomUUID().toString(),
							Map.of("method", "card", "card", Map.of("number", "4242424242424242", "exp_month", 12,
									"exp_year", 2099, "cvc", "123")))));
			int first = futures.get(0).get(10, TimeUnit.SECONDS).statusCode();
			int second = futures.get(1).get(10, TimeUnit.SECONDS).statusCode();
			assertThat(List.of(first, second)).containsExactlyInAnyOrder(200, 409);
		} finally {
			pool.shutdown();
		}

		JsonNode detail = json.readTree(get(s.client(), "/v1/payments/" + paymentId).body());
		assertThat(detail.get("attempts")).hasSize(1);
		JsonNode history = json.readTree(get(s.client(), "/v1/ledger/transactions?payment_id=" + paymentId).body());
		assertThat(history.get("data")).hasSize(1);
	}

	@Test
	void upiSucceedsThroughTheResolverWithoutAFurtherClientRequest() throws Exception {
		Session s = registerMerchant("upi-success@example.com");
		String paymentId = createPayment(s, 7_500);

		HttpResponse<String> confirm = post(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
				UUID.randomUUID().toString(), Map.of("method", "upi", "upi", Map.of("vpa", "success@surepay")));
		assertThat(confirm.statusCode()).isEqualTo(200);
		JsonNode confirmBody = json.readTree(confirm.body());
		assertThat(confirmBody.get("status").stringValue()).isEqualTo("processing");
		String attemptId = confirmBody.get("latest_attempt").get("id").stringValue();

		// The resolver job (docs/ROADMAP.md 04.5) runs independently of this request;
		// invoking it directly proves resolution needs nothing held by the original
		// request/connection, only what is persisted in Postgres.
		paymentService.resolveUpiAttempt(attemptId);

		JsonNode resolved = json.readTree(get(s.client(), "/v1/payments/" + paymentId).body());
		assertThat(resolved.get("status").stringValue()).isEqualTo("succeeded");
		assertThat(resolved.get("fee_amount").longValue()).isEqualTo(0); // default UPI fee is 0%
	}

	@Test
	void eachMerchantSeesOnlyItsOwnPayments() throws Exception {
		Session a = registerMerchant("paymentsA@example.com");
		Session b = registerMerchant("paymentsB@example.com");
		String paymentId = createPayment(a, 5_000);

		assertThat(get(b.client(), "/v1/payments/" + paymentId).statusCode()).isEqualTo(404);
		JsonNode listB = json.readTree(get(b.client(), "/v1/payments").body());
		assertThat(listB.get("data")).isEmpty();
	}

	@Test
	void filtersSearchAndExportAreMerchantScopedAndSafe() throws Exception {
		Session s = registerMerchant("filters@example.com");
		String succeededId = createPayment(s, 10_000);
		post(s.client(), "/v1/payments/" + succeededId + "/confirm", s.csrf(), UUID.randomUUID().toString(),
				Map.of("method", "card", "card",
						Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")));
		String openId = createPayment(s, 3_000);

		JsonNode succeededOnly =
				json.readTree(get(s.client(), "/v1/payments?status=succeeded").body());
		assertThat(succeededOnly.get("data")).hasSize(1);

		JsonNode byId = json.readTree(get(s.client(), "/v1/payments?q=" + succeededId).body());
		assertThat(byId.get("data")).hasSize(1);

		JsonNode byAmount = json.readTree(get(s.client(), "/v1/payments?amount_gte=9000").body());
		assertThat(byAmount.get("data")).hasSize(1);

		HttpResponse<String> csv = get(s.client(), "/v1/payments/export");
		assertThat(csv.statusCode()).isEqualTo(200);
		assertThat(csv.body()).contains(succeededId).contains(openId);
		assertThat(csv.body()).startsWith("id,amount,currency,status,description,customer_email,fee_amount,"
				+ "net_amount,created_at\r\n");
	}

	@Test
	void csvExportNeutralisesFormulaInjection() throws Exception {
		Session s = registerMerchant("csv-injection@example.com");
		HttpResponse<String> response = post(s.client(), "/v1/payments", s.csrf(), UUID.randomUUID().toString(),
				Map.of("amount", 2_000, "description", "=cmd|'/c calc'!A1"));
		assertThat(response.statusCode()).isEqualTo(200);

		HttpResponse<String> csv = get(s.client(), "/v1/payments/export");
		assertThat(csv.body()).contains("'=cmd").doesNotContain(",=cmd");
	}

	@Test
	void ledgerBalanceReconcilesWithSucceededPaymentsMinusFees() throws Exception {
		Session s = registerMerchant("reconcile@example.com");
		for (long amount : List.of(10_000L, 25_000L, 7_500L)) {
			String paymentId = createPayment(s, amount);
			post(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(), UUID.randomUUID().toString(),
					Map.of("method", "card", "card",
							Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")));
		}
		// One declined attempt must not affect the reconciliation.
		String declinedId = createPayment(s, 1_000);
		post(s.client(), "/v1/payments/" + declinedId + "/confirm", s.csrf(), UUID.randomUUID().toString(),
				Map.of("method", "card", "card",
						Map.of("number", "4000000000000002", "exp_month", 12, "exp_year", 2099, "cvc", "123")));

		JsonNode list = json.readTree(get(s.client(), "/v1/payments?limit=10").body());
		long expectedBalance = 0;
		for (JsonNode payment : list.get("data")) {
			if ("succeeded".equals(payment.get("status").stringValue())) {
				expectedBalance += payment.get("amount").longValue() - payment.get("fee_amount").longValue();
			}
		}
		JsonNode balance = json.readTree(get(s.client(), "/v1/balance").body());
		assertThat(balance.get("amount").longValue()).isEqualTo(expectedBalance);
		assertThat(expectedBalance).isGreaterThan(0);
	}
}
