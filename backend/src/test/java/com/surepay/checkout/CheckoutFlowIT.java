package com.surepay.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.surepay.TestcontainersConfiguration;
import com.surepay.payments.PaymentService;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.sql.Timestamp;
import java.time.Instant;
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
import org.springframework.jdbc.core.simple.JdbcClient;

/** Hosted checkout and payment links over real HTTP (docs/ROADMAP.md Phase 05). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class CheckoutFlowIT {

	@LocalServerPort
	private int port;

	@Autowired
	private PaymentService paymentService;

	@Autowired
	private CheckoutSessionExpirer expirer;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private org.springframework.data.redis.core.StringRedisTemplate redis;

	private final ObjectMapper json = new ObjectMapper();
	private String base;

	@BeforeEach
	void setUp() {
		redis.getConnectionFactory().getConnection().serverCommands().flushAll();
		base = "http://localhost:" + port;
	}

	private record Merchant(HttpClient client, String csrf) {
	}

	private Merchant registerMerchant(String email) throws Exception {
		HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
		HttpResponse<String> response = client.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/auth/register"))
						.header("Content-Type", "application/json")
						.POST(BodyPublishers.ofString(json.writeValueAsString(
								Map.of("business_name", "Checkout Co " + email, "email", email,
										"password", "correct-password-1"))))
						.build(),
				BodyHandlers.ofString());
		assertThat(response.statusCode()).isEqualTo(200);
		String csrf = ((CookieManager) client.cookieHandler().orElseThrow()).getCookieStore().getCookies().stream()
				.filter(c -> c.getName().equals("sp_csrf")).findFirst().map(HttpCookie::getValue).orElseThrow();
		return new Merchant(client, csrf);
	}

	private HttpResponse<String> postAsMerchant(Merchant m, String path, Map<String, ?> body) throws Exception {
		return m.client().send(
				HttpRequest.newBuilder(URI.create(base + path))
						.header("Content-Type", "application/json")
						.header("Idempotency-Key", UUID.randomUUID().toString())
						.header("X-CSRF-Token", m.csrf())
						.POST(BodyPublishers.ofString(json.writeValueAsString(body)))
						.build(),
				BodyHandlers.ofString());
	}

	private HttpResponse<String> patchAsMerchant(Merchant m, String path, Map<String, ?> body) throws Exception {
		return m.client().send(
				HttpRequest.newBuilder(URI.create(base + path))
						.header("Content-Type", "application/json")
						.header("X-CSRF-Token", m.csrf())
						.method("PATCH", BodyPublishers.ofString(json.writeValueAsString(body)))
						.build(),
				BodyHandlers.ofString());
	}

	private HttpResponse<String> getAsMerchant(Merchant m, String path) throws Exception {
		return m.client().send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(), BodyHandlers.ofString());
	}

	private static final HttpClient PUBLIC = HttpClient.newBuilder().build();

	private HttpResponse<String> getPublic(String path) throws Exception {
		return PUBLIC.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(), BodyHandlers.ofString());
	}

	private HttpResponse<String> postPublic(String path, Map<String, ?> body, String idempotencyKey)
			throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
				.header("Content-Type", "application/json")
				.POST(BodyPublishers.ofString(json.writeValueAsString(body)));
		if (idempotencyKey != null) {
			builder.header("Idempotency-Key", idempotencyKey);
		}
		return PUBLIC.send(builder.build(), BodyHandlers.ofString());
	}

	private String createSession(Merchant m, long amount, String successUrl, String cancelUrl) throws Exception {
		var body = new java.util.HashMap<String, Object>();
		body.put("amount", amount);
		body.put("description", "Order 7");
		body.put("success_url", successUrl);
		body.put("cancel_url", cancelUrl);
		HttpResponse<String> response = postAsMerchant(m, "/v1/checkout/sessions", body);
		assertThat(response.statusCode()).isEqualTo(200);
		return json.readTree(response.body()).get("id").stringValue();
	}

	@Test
	void endToEndSessionPaysByCardAndCompletesTheSession() throws Exception {
		Merchant m = registerMerchant("checkout-card@example.com");
		String sessionId = createSession(m, 50000, "https://example.com/success", "https://example.com/cancel");

		JsonNode publicView = json.readTree(getPublic("/checkout/v1/sessions/" + sessionId).body());
		assertThat(publicView.get("status").stringValue()).isEqualTo("open");
		assertThat(publicView.get("merchant_name").stringValue()).contains("Checkout Co");

		HttpResponse<String> confirm = postPublic("/checkout/v1/sessions/" + sessionId + "/confirm",
				Map.of("method", "card", "card",
						Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")),
				UUID.randomUUID().toString());
		assertThat(confirm.statusCode()).isEqualTo(200);
		assertThat(json.readTree(confirm.body()).get("status").stringValue()).isEqualTo("completed");

		JsonNode merchantView = json.readTree(getAsMerchant(m, "/v1/checkout/sessions/" + sessionId).body());
		assertThat(merchantView.get("status").stringValue()).isEqualTo("completed");
	}

	@Test
	void endToEndSessionPaysByUpiAfterTheResolverRuns() throws Exception {
		Merchant m = registerMerchant("checkout-upi@example.com");
		String sessionId = createSession(m, 25000, "https://example.com/success", "https://example.com/cancel");

		HttpResponse<String> confirm = postPublic("/checkout/v1/sessions/" + sessionId + "/confirm",
				Map.of("method", "upi", "upi", Map.of("vpa", "success@surepay")), UUID.randomUUID().toString());
		assertThat(confirm.statusCode()).isEqualTo(200);
		assertThat(json.readTree(confirm.body()).get("status").stringValue()).isEqualTo("open");

		String attemptId = findPaymentAttemptId(sessionId);
		paymentService.resolveUpiAttempt(attemptId);

		JsonNode afterResolve = json.readTree(getPublic("/checkout/v1/sessions/" + sessionId).body());
		assertThat(afterResolve.get("status").stringValue()).isEqualTo("completed");
	}

	@Test
	void declineThenRetrySucceedsOnTheSameSession() throws Exception {
		Merchant m = registerMerchant("checkout-retry@example.com");
		String sessionId = createSession(m, 10000, null, null);

		HttpResponse<String> declined = postPublic("/checkout/v1/sessions/" + sessionId + "/confirm",
				Map.of("method", "card", "card",
						Map.of("number", "4000000000000002", "exp_month", 12, "exp_year", 2099, "cvc", "123")),
				UUID.randomUUID().toString());
		JsonNode declinedBody = json.readTree(declined.body());
		assertThat(declinedBody.get("status").stringValue()).isEqualTo("open");
		assertThat(declinedBody.get("latest_attempt").get("failure_code").stringValue()).isEqualTo("card_declined");

		HttpResponse<String> retried = postPublic("/checkout/v1/sessions/" + sessionId + "/confirm",
				Map.of("method", "card", "card",
						Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")),
				UUID.randomUUID().toString());
		assertThat(json.readTree(retried.body()).get("status").stringValue()).isEqualTo("completed");
	}

	@Test
	void doubleSubmitOnTheSameSessionNeverDoubleCharges() throws Exception {
		Merchant m = registerMerchant("checkout-double@example.com");
		String sessionId = createSession(m, 15000, null, null);

		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			List<Future<HttpResponse<String>>> futures = List.of(
					pool.submit(() -> postPublic("/checkout/v1/sessions/" + sessionId + "/confirm",
							Map.of("method", "card", "card", Map.of("number", "4242424242424242", "exp_month", 12,
									"exp_year", 2099, "cvc", "123")),
							UUID.randomUUID().toString())),
					pool.submit(() -> postPublic("/checkout/v1/sessions/" + sessionId + "/confirm",
							Map.of("method", "card", "card", Map.of("number", "4242424242424242", "exp_month", 12,
									"exp_year", 2099, "cvc", "123")),
							UUID.randomUUID().toString())));
			int first = futures.get(0).get(10, TimeUnit.SECONDS).statusCode();
			int second = futures.get(1).get(10, TimeUnit.SECONDS).statusCode();
			assertThat(List.of(first, second)).containsExactlyInAnyOrder(200, 409);
		} finally {
			pool.shutdown();
		}

		long attemptCount = countAttemptsForSession(sessionId);
		assertThat(attemptCount).isEqualTo(1);
	}

	@Test
	void unknownCompletedAndExpiredSessionsCannotBePaid() throws Exception {
		assertThat(postPublic("/checkout/v1/sessions/cs_test_doesnotexist/confirm",
				Map.of("method", "card", "card",
						Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")),
				UUID.randomUUID().toString()).statusCode()).isEqualTo(404);

		Merchant m = registerMerchant("checkout-states@example.com");
		String completedId = createSession(m, 10000, null, null);
		postPublic("/checkout/v1/sessions/" + completedId + "/confirm",
				Map.of("method", "card", "card",
						Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")),
				UUID.randomUUID().toString());
		HttpResponse<String> confirmCompleted = postPublic("/checkout/v1/sessions/" + completedId + "/confirm",
				Map.of("method", "card", "card",
						Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")),
				UUID.randomUUID().toString());
		assertThat(confirmCompleted.statusCode()).isEqualTo(409);

		String expiredId = createSession(m, 10000, null, null);
		forceExpiry(expiredId);
		HttpResponse<String> confirmExpired = postPublic("/checkout/v1/sessions/" + expiredId + "/confirm",
				Map.of("method", "card", "card",
						Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")),
				UUID.randomUUID().toString());
		assertThat(confirmExpired.statusCode()).isEqualTo(409);

		expirer.expireDue();
		JsonNode expiredView = json.readTree(getPublic("/checkout/v1/sessions/" + expiredId).body());
		assertThat(expiredView.get("status").stringValue()).isEqualTo("expired");
	}

	@Test
	void inactiveLinkCannotBePaid() throws Exception {
		Merchant m = registerMerchant("checkout-inactive-link@example.com");
		JsonNode link = json.readTree(
				postAsMerchant(m, "/v1/payment_links", Map.of("title", "Donate", "amount", 20000)).body());
		String linkId = link.get("id").stringValue();
		String slug = link.get("slug").stringValue();

		patchAsMerchant(m, "/v1/payment_links/" + linkId,
				Map.of("title", "Donate", "active", false));

		assertThat(getPublic("/checkout/v1/links/" + slug).statusCode()).isEqualTo(404);
		assertThat(postPublic("/checkout/v1/links/" + slug + "/sessions", Map.of(), null).statusCode())
				.isEqualTo(404);
	}

	@Test
	void unsafeRedirectUrlsAreRejected() throws Exception {
		Merchant m = registerMerchant("checkout-unsafe-redirect@example.com");
		HttpResponse<String> response = postAsMerchant(m, "/v1/checkout/sessions",
				Map.of("amount", 10000, "success_url", "javascript:alert(1)", "cancel_url",
						"https://example.com/cancel"));
		assertThat(response.statusCode()).isEqualTo(422);
		assertThat(response.body()).contains("unsafe_redirect_url");
	}

	@Test
	void publicResponsesExposeNoMerchantPrivateData() throws Exception {
		Merchant m = registerMerchant("checkout-private-data@example.com");
		String sessionId = createSession(m, 10000, null, null);

		String body = getPublic("/checkout/v1/sessions/" + sessionId).body();
		assertThat(body).doesNotContain("merchant_id").doesNotContain("fee_amount").doesNotContain("customer_email")
				.doesNotContain("metadata").doesNotContain("payment_id");
	}

	@Test
	void linkTotalsMatchThePaymentsTheyCameFrom() throws Exception {
		Merchant m = registerMerchant("checkout-link-totals@example.com");
		JsonNode link = json.readTree(
				postAsMerchant(m, "/v1/payment_links", Map.of("title", "Tip jar", "amount", 30000)).body());
		String linkId = link.get("id").stringValue();
		String slug = link.get("slug").stringValue();

		JsonNode session1 = json.readTree(postPublic("/checkout/v1/links/" + slug + "/sessions", Map.of(), null).body());
		postPublic("/checkout/v1/sessions/" + session1.get("id").stringValue() + "/confirm",
				Map.of("method", "card", "card",
						Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")),
				UUID.randomUUID().toString());

		JsonNode session2 = json.readTree(postPublic("/checkout/v1/links/" + slug + "/sessions", Map.of(), null).body());
		postPublic("/checkout/v1/sessions/" + session2.get("id").stringValue() + "/confirm",
				Map.of("method", "card", "card",
						Map.of("number", "4000000000000002", "exp_month", 12, "exp_year", 2099, "cvc", "123")),
				UUID.randomUUID().toString());

		JsonNode linkDetail = json.readTree(getAsMerchant(m, "/v1/payment_links/" + linkId).body());
		assertThat(linkDetail.get("successful_count").longValue()).isEqualTo(1);
		assertThat(linkDetail.get("successful_total").longValue()).isEqualTo(30000);
	}

	@Test
	void merchantACannotSeeOrEditMerchantBsLinksOrSessions() throws Exception {
		Merchant a = registerMerchant("checkoutA@example.com");
		Merchant b = registerMerchant("checkoutB@example.com");
		JsonNode link = json.readTree(
				postAsMerchant(b, "/v1/payment_links", Map.of("title", "B's link", "amount", 10000)).body());
		String sessionId = createSession(b, 10000, null, null);

		assertThat(getAsMerchant(a, "/v1/payment_links/" + link.get("id").stringValue()).statusCode())
				.isEqualTo(404);
		assertThat(patchAsMerchant(a, "/v1/payment_links/" + link.get("id").stringValue(),
				Map.of("title", "hijacked", "active", false)).statusCode()).isEqualTo(404);
		assertThat(getAsMerchant(a, "/v1/checkout/sessions/" + sessionId).statusCode()).isEqualTo(404);
	}

	/** Small raw-SQL helpers for the handful of checks these tests need that the public API deliberately doesn't expose. */
	private String findPaymentAttemptId(String sessionId) {
		String paymentId = jdbc.sql("select payment_id from checkout_sessions where id = :id")
				.param("id", sessionId).query(String.class).single();
		return jdbc.sql("select id from payment_attempts where payment_id = :paymentId order by created_at desc limit 1")
				.param("paymentId", paymentId).query(String.class).single();
	}

	private long countAttemptsForSession(String sessionId) {
		String paymentId = jdbc.sql("select payment_id from checkout_sessions where id = :id")
				.param("id", sessionId).query(String.class).single();
		return jdbc.sql("select count(*) from payment_attempts where payment_id = :paymentId")
				.param("paymentId", paymentId).query(Long.class).single();
	}

	private void forceExpiry(String sessionId) {
		jdbc.sql("update checkout_sessions set expires_at = :past where id = :id")
				.param("past", Timestamp.from(Instant.now().minusSeconds(60)))
				.param("id", sessionId)
				.update();
	}
}
