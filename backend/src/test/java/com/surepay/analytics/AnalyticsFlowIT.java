package com.surepay.analytics;

import static org.assertj.core.api.Assertions.assertThat;

import com.surepay.TestcontainersConfiguration;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Drives financial analytics over real HTTP against a known dataset
 * (docs/ROADMAP.md Phase 09): each summary metric checked against an
 * independent calculation (09.1), Asia/Kolkata day boundaries and empty
 * ranges (09.2), reconciliation with the ledger (09.3), merchant isolation,
 * and the dashboard-only/validation rules from docs/ARCHITECTURE.md section 7.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class AnalyticsFlowIT {

	private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");

	@LocalServerPort
	private int port;

	@Autowired
	private org.springframework.data.redis.core.StringRedisTemplate redis;

	@Autowired
	private JdbcClient jdbc;

	@Autowired
	private com.surepay.payments.PaymentService paymentService;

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
								Map.of("business_name", "Analytics Co " + email, "email", email,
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
				Map.of("amount", amount, "description", "Analytics test"));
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

	/** Confirms by UPI and immediately resolves it (docs/ROADMAP.md 04.5: the resolver normally runs on its own). */
	private JsonNode confirmUpi(Session s, String paymentId) throws Exception {
		HttpResponse<String> response = post(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
				UUID.randomUUID().toString(), Map.of("method", "upi", "upi", Map.of("vpa", "success@surepay")));
		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode confirmed = json.readTree(response.body());
		paymentService.resolveUpiAttempt(confirmed.get("latest_attempt").get("id").stringValue());
		return json.readTree(get(s.client(), "/v1/payments/" + paymentId).body());
	}

	private String refund(Session s, String paymentId, long amount) throws Exception {
		HttpResponse<String> response = post(s.client(), "/v1/refunds", s.csrf(), UUID.randomUUID().toString(),
				Map.of("payment_id", paymentId, "amount", amount));
		assertThat(response.statusCode()).isEqualTo(200);
		return json.readTree(response.body()).get("id").stringValue();
	}

	private JsonNode summary(HttpClient client, LocalDate from, LocalDate to) throws Exception {
		HttpResponse<String> response = get(client, "/v1/analytics/summary?from=" + from + "&to=" + to);
		assertThat(response.statusCode()).isEqualTo(200);
		return json.readTree(response.body());
	}

	private JsonNode timeseries(HttpClient client, LocalDate from, LocalDate to) throws Exception {
		HttpResponse<String> response = get(client, "/v1/analytics/timeseries?from=" + from + "&to=" + to);
		assertThat(response.statusCode()).isEqualTo(200);
		return json.readTree(response.body());
	}

	private void setSucceededAt(String paymentId, Instant at) {
		jdbc.sql("update payments set succeeded_at = :at where id = :id")
				.param("at", Timestamp.from(at)).param("id", paymentId).update();
	}

	private void setAttemptCompletedAt(String paymentId, Instant at) {
		jdbc.sql("update payment_attempts set completed_at = :at where payment_id = :id")
				.param("at", Timestamp.from(at)).param("id", paymentId).update();
	}

	private void setRefundCreatedAt(String refundId, Instant at) {
		jdbc.sql("update refunds set created_at = :at where id = :id")
				.param("at", Timestamp.from(at)).param("id", refundId).update();
	}

	private long feesPostedToLedger(String merchantId) {
		return jdbc.sql("select coalesce(sum(e.amount), 0) from ledger_entries e "
						+ "join ledger_accounts a on a.id = e.account_id "
						+ "where a.merchant_id = :merchantId and a.code = 'platform_fee_revenue' "
						+ "and e.direction = 'credit'")
				.param("merchantId", merchantId)
				.query(Long.class)
				.single();
	}

	@Test
	void eachMetricMatchesAnIndependentCalculationAndReconcilesWithTheLedger() throws Exception {
		Session s = registerMerchant("known-dataset@example.com");
		LocalDate today = LocalDate.now(KOLKATA);

		String p1 = createPayment(s, 10_000); // card, fee 200 (2%), net 9_800
		confirmCard(s, p1, "4242424242424242");
		String p2 = createPayment(s, 20_000); // card, fee 400
		confirmCard(s, p2, "5555555555554444");
		String p3 = createPayment(s, 15_000); // upi, fee 0
		confirmUpi(s, p3);
		String p4 = createPayment(s, 5_000); // declined -> failed attempt only
		confirmCard(s, p4, "4000000000000002");
		refund(s, p1, 3_000);

		JsonNode summary = summary(s.client(), today, today);
		assertThat(summary.get("gross_volume").longValue()).isEqualTo(45_000);
		assertThat(summary.get("payment_count").longValue()).isEqualTo(3);
		assertThat(summary.get("refund_volume").longValue()).isEqualTo(3_000);
		assertThat(summary.get("fees").longValue()).isEqualTo(600); // 200 + 400 + 0
		assertThat(summary.get("net_volume").longValue()).isEqualTo(41_400); // 45_000 - 3_000 - 600
		assertThat(summary.get("success_rate").doubleValue()).isEqualTo(0.75); // 3 succeeded / 4 completed
		assertThat(summary.get("average_payment").longValue()).isEqualTo(15_000); // 45_000 / 3

		Map<String, JsonNode> byMethod = new java.util.HashMap<>();
		summary.get("by_method").forEach(m -> byMethod.put(m.get("method").stringValue(), m));
		assertThat(byMethod.get("card").get("count").longValue()).isEqualTo(2);
		assertThat(byMethod.get("card").get("gross_volume").longValue()).isEqualTo(30_000);
		assertThat(byMethod.get("upi").get("count").longValue()).isEqualTo(1);
		assertThat(byMethod.get("upi").get("gross_volume").longValue()).isEqualTo(15_000);

		// docs/ROADMAP.md 09.3: the fee figure is sourced from the ledger itself, so it
		// reconciles with the ledger's own fee-revenue postings by construction.
		assertThat(summary.get("fees").longValue()).isEqualTo(feesPostedToLedger(s.merchantId()));
	}

	@Test
	void dayBoundariesAndEmptyRangesAreCorrect() throws Exception {
		Session s = registerMerchant("day-boundaries@example.com");
		LocalDate today = LocalDate.now(KOLKATA);
		LocalDate d2 = today.minusDays(40);
		LocalDate d1 = today.minusDays(39);

		Instant startOfD2 = d2.atStartOfDay(KOLKATA).toInstant();
		Instant justBeforeD2 = startOfD2.minusMillis(1);
		Instant endOfD1 = d1.plusDays(1).atStartOfDay(KOLKATA).toInstant().minusMillis(1);
		Instant startOfDayAfterD1 = d1.plusDays(1).atStartOfDay(KOLKATA).toInstant();
		Instant middayD1 = d1.atStartOfDay(KOLKATA).plusHours(12).toInstant();

		String included1 = createPayment(s, 10_000); // exactly the range's first instant
		confirmCard(s, included1, "4242424242424242");
		setSucceededAt(included1, startOfD2);
		setAttemptCompletedAt(included1, startOfD2);

		String included2 = createPayment(s, 20_000); // the last millisecond of the range
		confirmCard(s, included2, "4242424242424242");
		setSucceededAt(included2, endOfD1);
		setAttemptCompletedAt(included2, endOfD1);

		String excludedBefore = createPayment(s, 30_000); // one millisecond before the range
		confirmCard(s, excludedBefore, "4242424242424242");
		setSucceededAt(excludedBefore, justBeforeD2);
		setAttemptCompletedAt(excludedBefore, justBeforeD2);

		String excludedAfter = createPayment(s, 40_000); // the instant right after the range
		confirmCard(s, excludedAfter, "4242424242424242");
		setSucceededAt(excludedAfter, startOfDayAfterD1);
		setAttemptCompletedAt(excludedAfter, startOfDayAfterD1);

		String declinedInRange = createPayment(s, 5_000);
		confirmCard(s, declinedInRange, "4000000000000002");
		setAttemptCompletedAt(declinedInRange, middayD1);

		String declinedOutOfRange = createPayment(s, 5_000);
		confirmCard(s, declinedOutOfRange, "4000000000000002");
		setAttemptCompletedAt(declinedOutOfRange, justBeforeD2);

		String refundId = refund(s, included2, 5_000);
		setRefundCreatedAt(refundId, middayD1);

		JsonNode summary = summary(s.client(), d2, d1);
		assertThat(summary.get("gross_volume").longValue()).isEqualTo(30_000); // included1 + included2 only
		assertThat(summary.get("payment_count").longValue()).isEqualTo(2);
		assertThat(summary.get("refund_volume").longValue()).isEqualTo(5_000);
		assertThat(summary.get("fees").longValue()).isEqualTo(0); // real ledger postings are all "today"
		assertThat(summary.get("net_volume").longValue()).isEqualTo(25_000); // 30_000 - 5_000 - 0
		assertThat(summary.get("success_rate").doubleValue()).isCloseTo(2.0 / 3, org.assertj.core.data.Offset.offset(1e-9));
		assertThat(summary.get("average_payment").longValue()).isEqualTo(15_000);

		JsonNode series = timeseries(s.client(), d2, d1).get("data");
		assertThat(series.size()).isEqualTo(2);
		assertThat(series.get(0).get("date").stringValue()).isEqualTo(d2.toString());
		assertThat(series.get(0).get("gross_volume").longValue()).isEqualTo(10_000);
		assertThat(series.get(0).get("payment_count").longValue()).isEqualTo(1);
		assertThat(series.get(0).get("refund_volume").longValue()).isEqualTo(0);
		assertThat(series.get(1).get("date").stringValue()).isEqualTo(d1.toString());
		assertThat(series.get(1).get("gross_volume").longValue()).isEqualTo(20_000);
		assertThat(series.get(1).get("payment_count").longValue()).isEqualTo(1);
		assertThat(series.get(1).get("refund_volume").longValue()).isEqualTo(5_000);

		LocalDate emptyFrom = today.minusDays(400);
		LocalDate emptyTo = today.minusDays(399);
		JsonNode empty = summary(s.client(), emptyFrom, emptyTo);
		assertThat(empty.get("gross_volume").longValue()).isEqualTo(0);
		assertThat(empty.get("refund_volume").longValue()).isEqualTo(0);
		assertThat(empty.get("fees").longValue()).isEqualTo(0);
		assertThat(empty.get("net_volume").longValue()).isEqualTo(0);
		assertThat(empty.get("payment_count").longValue()).isEqualTo(0);
		assertThat(empty.get("success_rate").isNull()).isTrue();
		assertThat(empty.get("average_payment").isNull()).isTrue();
		assertThat(empty.get("by_method").size()).isEqualTo(0);

		JsonNode emptySeries = timeseries(s.client(), emptyFrom, emptyTo).get("data");
		assertThat(emptySeries.size()).isEqualTo(2);
		for (JsonNode point : emptySeries) {
			assertThat(point.get("gross_volume").longValue()).isEqualTo(0);
			assertThat(point.get("refund_volume").longValue()).isEqualTo(0);
		}
	}

	@Test
	void eachMerchantSeesOnlyItsOwnAnalytics() throws Exception {
		Session a = registerMerchant("analytics-isolation-a@example.com");
		Session b = registerMerchant("analytics-isolation-b@example.com");
		LocalDate today = LocalDate.now(KOLKATA);

		String aPayment = createPayment(a, 10_000);
		confirmCard(a, aPayment, "4242424242424242");

		String bPayment = createPayment(b, 50_000);
		confirmCard(b, bPayment, "4242424242424242");

		JsonNode aSummary = summary(a.client(), today, today);
		assertThat(aSummary.get("gross_volume").longValue()).isEqualTo(10_000);
		assertThat(aSummary.get("payment_count").longValue()).isEqualTo(1);

		JsonNode bSummary = summary(b.client(), today, today);
		assertThat(bSummary.get("gross_volume").longValue()).isEqualTo(50_000);
		assertThat(bSummary.get("payment_count").longValue()).isEqualTo(1);
	}

	@Test
	void anApiKeyCannotReadAnalytics() throws Exception {
		Session s = registerMerchant("analytics-api-key@example.com");
		HttpResponse<String> created = post(s.client(), "/v1/api_keys", s.csrf(), UUID.randomUUID().toString(),
				Map.of("name", "Automation"));
		String secret = json.readTree(created.body()).get("secret").stringValue();

		LocalDate today = LocalDate.now(KOLKATA);
		HttpClient bearer = HttpClient.newBuilder().build();
		HttpResponse<String> response = bearer.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/analytics/summary?from=" + today + "&to=" + today))
						.header("Authorization", "Bearer " + secret).GET().build(),
				BodyHandlers.ofString());
		assertThat(response.statusCode()).isEqualTo(403);
	}

	@Test
	void invalidDateRangesAreRejected() throws Exception {
		Session s = registerMerchant("analytics-validation@example.com");
		LocalDate today = LocalDate.now(KOLKATA);

		HttpResponse<String> reversed =
				get(s.client(), "/v1/analytics/summary?from=" + today + "&to=" + today.minusDays(1));
		assertThat(reversed.statusCode()).isEqualTo(422);
		assertThat(json.readTree(reversed.body()).get("error").get("code").stringValue())
				.isEqualTo("invalid_date_range");

		HttpResponse<String> tooLarge =
				get(s.client(), "/v1/analytics/summary?from=" + today.minusDays(400) + "&to=" + today);
		assertThat(tooLarge.statusCode()).isEqualTo(422);
		assertThat(json.readTree(tooLarge.body()).get("error").get("code").stringValue())
				.isEqualTo("date_range_too_large");
	}
}
