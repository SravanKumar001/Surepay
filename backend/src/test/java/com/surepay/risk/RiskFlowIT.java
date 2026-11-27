package com.surepay.risk;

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
import java.util.HashMap;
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
 * Drives fraud detection over real HTTP (docs/ROADMAP.md Phase 07): rule
 * thresholds at/below/above and enabled/disabled, blocked attempts posting
 * no ledger entry, flagged ones proceeding into review, the always-blocked
 * test instrument, merchant isolation of rules and velocity counts, API
 * keys being refused, and risk not breaking the confirm concurrency
 * guarantee.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class RiskFlowIT {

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
								Map.of("business_name", "Risk Co " + email, "email", email,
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
				.header("X-CSRF-Token", csrf)
				.POST(BodyPublishers.ofString(json.writeValueAsString(body)));
		if (idempotencyKey != null) {
			builder.header("Idempotency-Key", idempotencyKey);
		}
		return client.send(builder.build(), BodyHandlers.ofString());
	}

	private HttpResponse<String> put(HttpClient client, String path, String csrf, Map<String, ?> body)
			throws Exception {
		return client.send(
				HttpRequest.newBuilder(URI.create(base + path))
						.header("Content-Type", "application/json")
						.header("X-CSRF-Token", csrf)
						.method("PUT", BodyPublishers.ofString(json.writeValueAsString(body)))
						.build(),
				BodyHandlers.ofString());
	}

	private HttpResponse<String> get(HttpClient client, String path) throws Exception {
		return client.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(), BodyHandlers.ofString());
	}

	private String createPayment(Session s, long amount, String customerEmail) throws Exception {
		Map<String, Object> body = new HashMap<>();
		body.put("amount", amount);
		body.put("description", "Risk test");
		body.put("customer_email", customerEmail);
		HttpResponse<String> response = post(s.client(), "/v1/payments", s.csrf(), UUID.randomUUID().toString(), body);
		assertThat(response.statusCode()).isEqualTo(200);
		return json.readTree(response.body()).get("id").stringValue();
	}

	private JsonNode confirmCard(Session s, String paymentId, String number) throws Exception {
		HttpResponse<String> response = post(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
				UUID.randomUUID().toString(),
				Map.of("method", "card", "card", Map.of("number", number, "exp_month", 12, "exp_year", 2099, "cvc",
						"123")));
		assertThat(response.statusCode()).isEqualTo(200);
		return json.readTree(response.body());
	}

	private long ledgerTransactionCount(String paymentId) {
		return jdbc.sql("select count(*) from ledger_transactions where payment_id = :id")
				.param("id", paymentId).query(Long.class).single();
	}

	@Test
	void amountAboveThresholdFlagsOnlyWhenEnabledAndOverTheConfiguredAmount() throws Exception {
		Session s = registerMerchant("amount-threshold@example.com");
		put(s.client(), "/v1/risk/rules/amount_threshold", s.csrf(),
				Map.of("enabled", true, "action", "flag", "threshold_amount", 500_000));

		String atThreshold = createPayment(s, 500_000, null);
		JsonNode atResult = confirmCard(s, atThreshold, "4242424242424242");
		assertThat(atResult.get("status").stringValue()).isEqualTo("succeeded");
		JsonNode atAssessment = latestAssessment(s, atThreshold);
		assertThat(atAssessment.get("outcome").stringValue()).isEqualTo("allow");

		String overThreshold = createPayment(s, 500_001, null);
		confirmCard(s, overThreshold, "4242424242424242");
		JsonNode overAssessment = latestAssessment(s, overThreshold);
		assertThat(overAssessment.get("outcome").stringValue()).isEqualTo("flag");
		assertThat(overAssessment.get("matched_rules").toString()).contains("amount_threshold");
		assertThat(overAssessment.get("review_status").stringValue()).isEqualTo("open");

		put(s.client(), "/v1/risk/rules/amount_threshold", s.csrf(),
				Map.of("enabled", false, "action", "flag", "threshold_amount", 500_000));
		String disabledCase = createPayment(s, 900_000, null);
		confirmCard(s, disabledCase, "4242424242424242");
		assertThat(latestAssessment(s, disabledCase).get("outcome").stringValue()).isEqualTo("allow");
	}

	@Test
	void attemptVelocityFlagsOnceTheConfiguredCountIsReached() throws Exception {
		Session s = registerMerchant("attempt-velocity@example.com");
		put(s.client(), "/v1/risk/rules/attempt_velocity", s.csrf(),
				Map.of("enabled", true, "action", "flag", "threshold_count", 2, "window_seconds", 600));

		String p1 = createPayment(s, 5_000, null);
		confirmCard(s, p1, "4242424242424242"); // 1st attempt on this instrument: prior count 0
		assertThat(latestAssessment(s, p1).get("outcome").stringValue()).isEqualTo("allow");

		String p2 = createPayment(s, 5_000, null);
		confirmCard(s, p2, "4242424242424242"); // 2nd: prior count 1, still below threshold 2
		assertThat(latestAssessment(s, p2).get("outcome").stringValue()).isEqualTo("allow");

		String p3 = createPayment(s, 5_000, null);
		confirmCard(s, p3, "4242424242424242"); // 3rd: prior count 2 >= threshold -> flag
		JsonNode flagged = latestAssessment(s, p3);
		assertThat(flagged.get("outcome").stringValue()).isEqualTo("flag");
		assertThat(flagged.get("matched_rules").toString()).contains("attempt_velocity");
	}

	@Test
	void declineVelocityBlocksFurtherAttemptsOnceTheConfiguredDeclineCountIsReached() throws Exception {
		Session s = registerMerchant("decline-velocity@example.com");
		put(s.client(), "/v1/risk/rules/decline_velocity", s.csrf(),
				Map.of("enabled", true, "action", "block", "threshold_count", 2, "window_seconds", 600));

		String p1 = createPayment(s, 5_000, null);
		JsonNode r1 = confirmCard(s, p1, "4000000000000002"); // declines; prior failed count 0
		assertThat(r1.get("latest_attempt").get("failure_code").stringValue()).isEqualTo("card_declined");

		String p2 = createPayment(s, 5_000, null);
		JsonNode r2 = confirmCard(s, p2, "4000000000000002"); // declines; prior failed count 1, below threshold
		assertThat(r2.get("latest_attempt").get("failure_code").stringValue()).isEqualTo("card_declined");

		String p3 = createPayment(s, 5_000, null);
		// Same declining instrument again: prior failed count is now 2 >= threshold, so risk
		// blocks it outright instead of ever consulting the simulator.
		JsonNode r3 = confirmCard(s, p3, "4000000000000002");
		assertThat(r3.get("status").stringValue()).isEqualTo("requires_payment_method");
		assertThat(r3.get("latest_attempt").get("failure_code").stringValue()).isEqualTo("blocked_by_risk");
		assertThat(ledgerTransactionCount(p3)).isZero();
		JsonNode blocked = latestAssessment(s, p3);
		assertThat(blocked.get("outcome").stringValue()).isEqualTo("block");
		assertThat(blocked.get("matched_rules").toString()).contains("decline_velocity");
	}

	@Test
	void blocklistBlocksByEmailAndByInstrumentAndNeverPostsALedgerEntry() throws Exception {
		Session s = registerMerchant("blocklist@example.com");

		String flaggedEmailPayment = createPayment(s, 5_000, "fraud@example.com");
		HttpResponse<String> addEmail = post(s.client(), "/v1/risk/blocklist", s.csrf(), null,
				Map.of("kind", "email", "value", "fraud@example.com"));
		assertThat(addEmail.statusCode()).isEqualTo(200);

		JsonNode blockedByEmail = confirmCard(s, flaggedEmailPayment, "4242424242424242");
		assertThat(blockedByEmail.get("status").stringValue()).isEqualTo("requires_payment_method");
		assertThat(blockedByEmail.get("latest_attempt").get("failure_code").stringValue())
				.isEqualTo("blocked_by_risk");
		assertThat(ledgerTransactionCount(flaggedEmailPayment)).isZero();

		// A normal, allowed payment on a fresh instrument, to get an attempt_id to blocklist.
		String allowedPayment = createPayment(s, 5_000, null);
		JsonNode allowedResult = confirmCard(s, allowedPayment, "5555555555554444");
		String attemptId = allowedResult.get("latest_attempt").get("id").stringValue();
		assertThat(allowedResult.get("status").stringValue()).isEqualTo("succeeded");

		HttpResponse<String> addInstrument = post(s.client(), "/v1/risk/blocklist", s.csrf(), null,
				Map.of("kind", "instrument", "attempt_id", attemptId));
		assertThat(addInstrument.statusCode()).isEqualTo(200);

		String secondPaymentSameCard = createPayment(s, 5_000, null);
		JsonNode blockedByInstrument = confirmCard(s, secondPaymentSameCard, "5555555555554444");
		assertThat(blockedByInstrument.get("latest_attempt").get("failure_code").stringValue())
				.isEqualTo("blocked_by_risk");
		assertThat(ledgerTransactionCount(secondPaymentSameCard)).isZero();
	}

	@Test
	void alwaysBlockedTestInstrumentIgnoresEveryRuleBeingDisabled() throws Exception {
		Session s = registerMerchant("always-blocked@example.com");
		for (String type : List.of("amount_threshold", "attempt_velocity", "decline_velocity", "blocklist")) {
			put(s.client(), "/v1/risk/rules/" + type, s.csrf(), Map.of("enabled", false, "action", "flag"));
		}

		String paymentId = createPayment(s, 5_000, null);
		JsonNode result = confirmCard(s, paymentId, "4100000000000019");
		assertThat(result.get("status").stringValue()).isEqualTo("requires_payment_method");
		assertThat(result.get("latest_attempt").get("failure_code").stringValue()).isEqualTo("blocked_by_risk");
		JsonNode assessment = latestAssessment(s, paymentId);
		assertThat(assessment.get("outcome").stringValue()).isEqualTo("block");
		assertThat(assessment.get("matched_rules").size()).isEqualTo(1);
		assertThat(assessment.get("matched_rules").toString()).contains("test_instrument");
	}

	@Test
	void reviewingAFlaggedAssessmentWorksOnceAndNotAgain() throws Exception {
		Session s = registerMerchant("review@example.com");
		put(s.client(), "/v1/risk/rules/amount_threshold", s.csrf(),
				Map.of("enabled", true, "action", "flag", "threshold_amount", 1_000));
		String paymentId = createPayment(s, 5_000, null);
		confirmCard(s, paymentId, "4242424242424242");
		JsonNode assessment = latestAssessment(s, paymentId);
		String id = assessment.get("id").stringValue();
		assertThat(assessment.get("review_status").stringValue()).isEqualTo("open");

		HttpResponse<String> review = post(s.client(), "/v1/risk/assessments/" + id + "/review", s.csrf(), null,
				Map.of("status", "safe"));
		assertThat(review.statusCode()).isEqualTo(200);
		JsonNode reviewed = json.readTree(review.body());
		assertThat(reviewed.get("review_status").stringValue()).isEqualTo("safe");
		assertThat(reviewed.get("reviewed_by").stringValue()).isNotBlank();

		HttpResponse<String> reviewAgain = post(s.client(), "/v1/risk/assessments/" + id + "/review", s.csrf(), null,
				Map.of("status", "fraud"));
		assertThat(reviewAgain.statusCode()).isEqualTo(409);
	}

	@Test
	void rulesAndVelocityCountsNeverCrossMerchants() throws Exception {
		Session a = registerMerchant("isolationA@example.com");
		Session b = registerMerchant("isolationB@example.com");

		put(a.client(), "/v1/risk/rules/amount_threshold", a.csrf(),
				Map.of("enabled", true, "action", "block", "threshold_amount", 1_000));
		JsonNode bRules = json.readTree(get(b.client(), "/v1/risk/rules").body());
		long bThreshold = -1;
		for (JsonNode rule : bRules) {
			if (rule.get("type").stringValue().equals("amount_threshold")) {
				bThreshold = rule.get("threshold_amount").longValue();
			}
		}
		assertThat(bThreshold).isEqualTo(10_000_000L); // merchant B still has the untouched default

		put(a.client(), "/v1/risk/rules/attempt_velocity", a.csrf(),
				Map.of("enabled", true, "action", "flag", "threshold_count", 1, "window_seconds", 600));
		// Below merchant A's own 1,000-paise amount_threshold (now set to "block"), so only
		// attempt_velocity can match here.
		String aPayment1 = createPayment(a, 500, null);
		confirmCard(a, aPayment1, "4242424242424242");
		String aPayment2 = createPayment(a, 500, null);
		confirmCard(a, aPayment2, "4242424242424242");
		assertThat(latestAssessment(a, aPayment2).get("outcome").stringValue()).isEqualTo("flag");

		put(b.client(), "/v1/risk/rules/attempt_velocity", b.csrf(),
				Map.of("enabled", true, "action", "flag", "threshold_count", 1, "window_seconds", 600));
		String bPayment1 = createPayment(b, 500, null);
		confirmCard(b, bPayment1, "4242424242424242"); // merchant B's own first attempt on this card: still allow
		assertThat(latestAssessment(b, bPayment1).get("outcome").stringValue()).isEqualTo("allow");
	}

	@Test
	void anApiKeyCannotReadOrChangeRiskConfiguration() throws Exception {
		Session s = registerMerchant("keys-blocked@example.com");
		HttpResponse<String> created = post(s.client(), "/v1/api_keys", s.csrf(), null, Map.of("name", "Automation"));
		String secret = json.readTree(created.body()).get("secret").stringValue();

		HttpClient bearer = HttpClient.newBuilder().build();
		HttpResponse<String> getRules = bearer.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/risk/rules"))
						.header("Authorization", "Bearer " + secret).GET().build(),
				BodyHandlers.ofString());
		assertThat(getRules.statusCode()).isEqualTo(403);

		HttpResponse<String> putRule = bearer.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/risk/rules/amount_threshold"))
						.header("Authorization", "Bearer " + secret)
						.header("Content-Type", "application/json")
						.method("PUT", BodyPublishers.ofString(
								json.writeValueAsString(Map.of("enabled", false, "action", "flag"))))
						.build(),
				BodyHandlers.ofString());
		assertThat(putRule.statusCode()).isEqualTo(403);
	}

	@Test
	void concurrentConfirmsStillYieldAtMostOneSuccessAndOneLedgerEntryWithRiskInTheLoop() throws Exception {
		Session s = registerMerchant("concurrent-with-risk@example.com");
		String paymentId = createPayment(s, 10_000, null);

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

		assertThat(ledgerTransactionCount(paymentId)).isEqualTo(1);
	}

	private JsonNode latestAssessment(Session s, String paymentId) throws Exception {
		JsonNode list = json.readTree(
				get(s.client(), "/v1/risk/assessments?payment_id=" + paymentId).body());
		return list.get("data").get(0);
	}
}
