package com.surepay.webhooks;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.surepay.TestcontainersConfiguration;
import com.sun.net.httpserver.HttpServer;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;

/**
 * Webhook delivery against a real local receiver (docs/ROADMAP.md
 * 08.1-08.4), with {@code surepay.webhooks.allow-local = true} so this
 * backend can actually reach it. The retry schedule is driven by a
 * controllable {@link Clock} bean instead of real waiting.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
		"surepay.webhooks.allow-local=true", "surepay.webhooks.delivery-worker-enabled=false" })
class WebhookDeliveryFlowIT {

	@TestConfiguration
	static class ClockConfig {
		@Bean
		@Primary
		Clock testClock() {
			return TEST_CLOCK;
		}
	}

	static final MutableClock TEST_CLOCK = new MutableClock(Instant.now());

	static final class MutableClock extends Clock {
		private volatile Instant instant;

		MutableClock(Instant instant) {
			this.instant = instant;
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return instant;
		}

		void advance(Duration amount) {
			instant = instant.plus(amount);
		}
	}

	@LocalServerPort
	private int port;

	@Autowired
	private org.springframework.data.redis.core.StringRedisTemplate redis;

	@Autowired
	private org.springframework.jdbc.core.simple.JdbcClient jdbc;

	@Autowired
	private WebhookDeliveryWorker worker;

	private final ObjectMapper json = new ObjectMapper();
	private String base;
	private HttpServer receiver;
	private int receiverPort;
	private final AtomicInteger nextStatus = new AtomicInteger(200);
	private final List<String> receivedBodies = new CopyOnWriteArrayList<>();
	private final List<String> receivedSignatures = new CopyOnWriteArrayList<>();

	@BeforeEach
	void setUp() throws Exception {
		redis.getConnectionFactory().getConnection().serverCommands().flushAll();
		base = "http://localhost:" + port;
		TEST_CLOCK.instant = Instant.now();
		nextStatus.set(200);
		receivedBodies.clear();
		receivedSignatures.clear();

		receiver = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		receiver.createContext("/hook", exchange -> {
			byte[] body = exchange.getRequestBody().readAllBytes();
			receivedBodies.add(new String(body, StandardCharsets.UTF_8));
			receivedSignatures.add(exchange.getRequestHeaders().getFirst("SurePay-Signature"));
			exchange.sendResponseHeaders(nextStatus.get(), -1);
			exchange.close();
		});
		receiver.createContext("/redirect", exchange -> {
			exchange.getResponseHeaders().add("Location", "http://127.0.0.1:1/elsewhere");
			exchange.sendResponseHeaders(302, -1);
			exchange.close();
		});
		receiver.start();
		receiverPort = receiver.getAddress().getPort();
	}

	@AfterEach
	void tearDown() {
		receiver.stop(0);
	}

	private record Session(HttpClient client, String csrf) {
	}

	private Session registerMerchant(String email) throws Exception {
		HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
		HttpResponse<String> response = client.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/auth/register"))
						.header("Content-Type", "application/json")
						.POST(BodyPublishers.ofString(json.writeValueAsString(
								Map.of("business_name", "Webhooks Delivery Co " + email, "email", email,
										"password", "correct-password-1"))))
						.build(),
				BodyHandlers.ofString());
		assertThat(response.statusCode()).isEqualTo(200);
		String csrf = ((CookieManager) client.cookieHandler().orElseThrow()).getCookieStore().getCookies().stream()
				.filter(c -> c.getName().equals("sp_csrf")).findFirst().map(HttpCookie::getValue).orElseThrow();
		return new Session(client, csrf);
	}

	private HttpResponse<String> post(HttpClient client, String path, String csrf, Map<String, ?> body)
			throws Exception {
		return client.send(
				HttpRequest.newBuilder(URI.create(base + path))
						.header("Content-Type", "application/json")
						.header("X-CSRF-Token", csrf)
						.POST(BodyPublishers.ofString(json.writeValueAsString(body)))
						.build(),
				BodyHandlers.ofString());
	}

	private HttpResponse<String> postIdempotent(HttpClient client, String path, String csrf, Map<String, ?> body)
			throws Exception {
		return client.send(
				HttpRequest.newBuilder(URI.create(base + path))
						.header("Content-Type", "application/json")
						.header("X-CSRF-Token", csrf)
						.header("Idempotency-Key", UUID.randomUUID().toString())
						.POST(BodyPublishers.ofString(json.writeValueAsString(body)))
						.build(),
				BodyHandlers.ofString());
	}

	private String createPaidPayment(Session s) throws Exception {
		HttpResponse<String> created = postIdempotent(s.client(), "/v1/payments", s.csrf(),
				Map.of("amount", 5_000, "description", "Webhook test"));
		String paymentId = json.readTree(created.body()).get("id").stringValue();
		HttpResponse<String> confirm = postIdempotent(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
				Map.of("method", "card", "card",
						Map.of("number", "4242424242424242", "exp_month", 12, "exp_year", 2099, "cvc", "123")));
		assertThat(confirm.statusCode()).isEqualTo(200);
		return paymentId;
	}

	private String createEndpoint(Session s, String path) throws Exception {
		HttpResponse<String> created = post(s.client(), "/v1/webhook_endpoints", s.csrf(),
				Map.of("url", "http://127.0.0.1:" + receiverPort + path, "enabled_events",
						List.of("payment.succeeded")));
		assertThat(created.statusCode()).isEqualTo(201);
		return json.readTree(created.body()).get("secret").stringValue();
	}

	private String findDeliveryIdForPayment(String paymentId) {
		return jdbc.sql("select d.id from webhook_deliveries d join events e on e.id = d.event_id "
						+ "where e.payment_id = :paymentId")
				.param("paymentId", paymentId).query(String.class).single();
	}

	@Test
	void aLocalReceiverVerifiesTheSignatureAndATamperedBodyFails() throws Exception {
		Session s = registerMerchant("webhook-signature@example.com");
		String secret = createEndpoint(s, "/hook");
		String paymentId = createPaidPayment(s);

		worker.deliverDue();

		assertThat(receivedBodies).hasSize(1);
		String body = receivedBodies.get(0);
		String signature = receivedSignatures.get(0);
		long t = Long.parseLong(signature.split(",")[0].substring(2));

		assertThat(WebhookSigner.header(secret, t, body)).isEqualTo(signature);
		assertThat(WebhookSigner.header(secret, t, body + "tampered")).isNotEqualTo(signature);

		String deliveryId = findDeliveryIdForPayment(paymentId);
		String status = jdbc.sql("select status from webhook_deliveries where id = :id")
				.param("id", deliveryId).query(String.class).single();
		assertThat(status).isEqualTo("succeeded");
	}

	@Test
	void eventsExistIfAndOnlyIfThePaymentTransactionCommitted() throws Exception {
		Session s = registerMerchant("webhook-outbox@example.com");
		createEndpoint(s, "/hook");

		HttpResponse<String> created = postIdempotent(s.client(), "/v1/payments", s.csrf(),
				Map.of("amount", 5_000, "description", "Outbox test"));
		String paymentId = json.readTree(created.body()).get("id").stringValue();

		HttpResponse<String> rejected = postIdempotent(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
				Map.of("method", "card", "card",
						Map.of("number", "4111111111111111", "exp_month", 12, "exp_year", 2099, "cvc", "123")));
		assertThat(rejected.statusCode()).isEqualTo(422); // rolled back: not a recognised test instrument
		long eventsAfterRejection = countEvents(paymentId);
		assertThat(eventsAfterRejection).isZero();

		HttpResponse<String> declined = postIdempotent(s.client(), "/v1/payments/" + paymentId + "/confirm", s.csrf(),
				Map.of("method", "card", "card",
						Map.of("number", "4000000000000002", "exp_month", 12, "exp_year", 2099, "cvc", "123")));
		assertThat(declined.statusCode()).isEqualTo(200); // committed: a real, recorded decline
		assertThat(countEvents(paymentId)).isEqualTo(1);
	}

	private long countEvents(String paymentId) {
		return jdbc.sql("select count(*) from events where payment_id = :id")
				.param("id", paymentId).query(Long.class).single();
	}

	@Test
	void redirectsAreNotFollowedAndCountAsAFailedAttempt() throws Exception {
		Session s = registerMerchant("webhook-redirect@example.com");
		createEndpoint(s, "/redirect");
		String paymentId = createPaidPayment(s);
		String deliveryId = findDeliveryIdForPayment(paymentId);

		worker.deliverDue();

		String status = jdbc.sql("select status from webhook_deliveries where id = :id")
				.param("id", deliveryId).query(String.class).single();
		int attemptCount = jdbc.sql("select attempt_count from webhook_deliveries where id = :id")
				.param("id", deliveryId).query(Integer.class).single();
		assertThat(status).isEqualTo("pending"); // not succeeded: a 302 is never a 2xx
		assertThat(attemptCount).isEqualTo(1);
		Integer responseStatus = jdbc.sql("select response_status from webhook_delivery_attempts "
						+ "where delivery_id = :id")
				.param("id", deliveryId).query(Integer.class).single();
		assertThat(responseStatus).isEqualTo(302); // received, but never followed
	}

	@Test
	void theRetryScheduleRunsToFinalFailureThenAResendSucceeds() throws Exception {
		Session s = registerMerchant("webhook-retry@example.com");
		createEndpoint(s, "/hook");
		String paymentId = createPaidPayment(s);
		String deliveryId = findDeliveryIdForPayment(paymentId);

		nextStatus.set(500);
		int[] scheduleMinutes = {1, 5, 30, 120, 720};
		for (int attempt = 1; attempt <= WebhookDeliveryWorker.MAX_ATTEMPTS; attempt++) {
			worker.deliverDue();
			var row = jdbc.sql("select status, attempt_count, next_attempt_at from webhook_deliveries "
							+ "where id = :id")
					.param("id", deliveryId).query((rs, n) -> new Object[] {
							rs.getString("status"), rs.getInt("attempt_count"), rs.getTimestamp("next_attempt_at") })
					.single();
			assertThat((Integer) row[1]).isEqualTo(attempt);
			if (attempt < WebhookDeliveryWorker.MAX_ATTEMPTS) {
				assertThat(row[0]).isEqualTo("pending");
				Instant expectedNext = TEST_CLOCK.instant().plus(Duration.ofMinutes(scheduleMinutes[attempt - 1]));
				assertThat(((Timestamp) row[2]).toInstant())
						.isCloseTo(expectedNext, org.assertj.core.api.Assertions.within(2, java.time.temporal.ChronoUnit.SECONDS));
				TEST_CLOCK.advance(Duration.ofMinutes(scheduleMinutes[attempt - 1]).plusSeconds(1));
			} else {
				assertThat(row[0]).isEqualTo("failed");
			}
		}

		nextStatus.set(200);
		HttpResponse<String> resend =
				post(s.client(), "/v1/webhook_deliveries/" + deliveryId + "/resend", s.csrf(), Map.of());
		assertThat(resend.statusCode()).isEqualTo(200);
		assertThat(json.readTree(resend.body()).get("status").stringValue()).isEqualTo("pending");

		worker.deliverDue();
		String finalStatus = jdbc.sql("select status from webhook_deliveries where id = :id")
				.param("id", deliveryId).query(String.class).single();
		assertThat(finalStatus).isEqualTo("succeeded");
	}

	@Test
	void aLeaseThatExpiresBeforeSendingCompletesIsReclaimedNotLost() throws Exception {
		Session s = registerMerchant("webhook-crash@example.com");
		createEndpoint(s, "/hook");
		String paymentId = createPaidPayment(s);
		String deliveryId = findDeliveryIdForPayment(paymentId);

		List<String> claimed = worker.claimDue(); // leases it, as if a worker were about to send...
		assertThat(claimed).contains(deliveryId);
		String lockedDuringLease = jdbc.sql("select locked_until from webhook_deliveries where id = :id")
				.param("id", deliveryId).query(String.class).single();
		assertThat(lockedDuringLease).isNotNull();
		// ...and then crashed before ever sending or recording an outcome.

		TEST_CLOCK.advance(Duration.ofSeconds(31)); // past the 30 s lease
		List<String> reclaimed = worker.claimDue();
		assertThat(reclaimed).contains(deliveryId);
		worker.deliverOne(deliveryId);

		String status = jdbc.sql("select status from webhook_deliveries where id = :id")
				.param("id", deliveryId).query(String.class).single();
		assertThat(status).isEqualTo("succeeded");
		assertThat(receivedBodies).hasSize(1); // delivered exactly once, not lost and not duplicated
	}
}
