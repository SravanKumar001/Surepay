package com.surepay.identity;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.surepay.TestcontainersConfiguration;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * Drives the real HTTP cookie flow end to end with the JDK's own
 * {@link HttpClient} and a {@link CookieManager} (no extra test
 * dependency), the way a browser actually behaves: register, login,
 * refresh rotation and reuse detection, logout, CSRF, rate limiting and
 * merchant isolation.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class AuthFlowIT {

	@LocalServerPort
	private int port;

	@Autowired
	private org.springframework.data.redis.core.StringRedisTemplate redis;

	private final ObjectMapper json = new ObjectMapper();
	private HttpClient client;
	private String base;

	@BeforeEach
	void setUp() {
		// Rate-limit counters live in Redis across the whole test class; without this,
		// one test's attempts would count against the next test's limits.
		redis.getConnectionFactory().getConnection().serverCommands().flushAll();
		client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
		base = "http://localhost:" + port;
	}

	private HttpResponse<String> post(String path, Map<String, ?> body) throws Exception {
		return post(path, body, null);
	}

	private HttpResponse<String> post(String path, Map<String, ?> body, String csrf) throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
				.header("Content-Type", "application/json")
				.POST(BodyPublishers.ofString(json.writeValueAsString(body)));
		if (csrf != null) {
			builder.header("X-CSRF-Token", csrf);
		}
		return client.send(builder.build(), BodyHandlers.ofString());
	}

	private HttpResponse<String> get(String path) throws Exception {
		return client.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(), BodyHandlers.ofString());
	}

	private HttpResponse<String> patch(String path, Map<String, ?> body, String csrf) throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
				.header("Content-Type", "application/json")
				.method("PATCH", BodyPublishers.ofString(json.writeValueAsString(body)));
		if (csrf != null) {
			builder.header("X-CSRF-Token", csrf);
		}
		return client.send(builder.build(), BodyHandlers.ofString());
	}

	private String csrfFromCookieJar(CookieManager manager) {
		return manager.getCookieStore().getCookies().stream()
				.filter(c -> c.getName().equals("sp_csrf"))
				.findFirst()
				.map(java.net.HttpCookie::getValue)
				.orElse(null);
	}

	private String register(String email, String password) throws Exception {
		HttpResponse<String> response =
				post("/v1/auth/register", Map.of("business_name", "Acme " + email, "email", email, "password", password));
		assertThat(response.statusCode()).isEqualTo(200);
		return csrfFromCookieJar((CookieManager) client.cookieHandler().orElseThrow());
	}

	@Test
	void registerThenMeThenLogoutThenMeFails() throws Exception {
		String email = "owner1@example.com";
		String csrf = register(email, "correct-password-1");

		JsonNode me = json.readTree(get("/v1/auth/me").body());
		assertThat(me.get("email").stringValue()).isEqualTo(email);
		assertThat(me.get("role").stringValue()).isEqualTo("owner");

		HttpResponse<String> logout = post("/v1/auth/logout", Map.of(), csrf);
		assertThat(logout.statusCode()).isEqualTo(204);

		assertThat(get("/v1/auth/me").statusCode()).isEqualTo(401);
	}

	@Test
	void duplicateEmailIsRejected() throws Exception {
		String email = "dup@example.com";
		register(email, "correct-password-1");
		// A different, unauthenticated client attempting the same email — not a repeat
		// request from the already-registered session.
		HttpClient other = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
		HttpResponse<String> second = other.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/auth/register"))
						.header("Content-Type", "application/json")
						.POST(BodyPublishers.ofString(json.writeValueAsString(
								Map.of("business_name", "Acme", "email", email, "password", "another-pass-1"))))
						.build(),
				BodyHandlers.ofString());
		assertThat(second.statusCode()).isEqualTo(409);
		assertThat(second.body()).contains("email_already_registered");
	}

	@Test
	void passwordShorterThan12BytesIsRejected() throws Exception {
		HttpResponse<String> response =
				post("/v1/auth/register", Map.of("business_name", "Acme", "email", "short@example.com", "password", "short"));
		assertThat(response.statusCode()).isEqualTo(422);
	}

	@Test
	void wrongPasswordAndUnknownEmailGiveTheSameAnswer() throws Exception {
		String email = "known@example.com";
		register(email, "correct-password-1");
		// New client: a fresh cookie jar, as a different browser tab would have.
		HttpClient other = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

		HttpResponse<String> wrongPassword = other.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/auth/login"))
						.header("Content-Type", "application/json")
						.POST(BodyPublishers.ofString(json.writeValueAsString(Map.of("email", email, "password", "nope"))))
						.build(),
				BodyHandlers.ofString());
		HttpResponse<String> unknownEmail = other.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/auth/login"))
						.header("Content-Type", "application/json")
						.POST(BodyPublishers.ofString(
								json.writeValueAsString(Map.of("email", "nobody@example.com", "password", "nope"))))
						.build(),
				BodyHandlers.ofString());

		assertThat(wrongPassword.statusCode()).isEqualTo(401);
		assertThat(unknownEmail.statusCode()).isEqualTo(401);
		assertThat(json.readTree(wrongPassword.body()).at("/error/code").stringValue())
				.isEqualTo(json.readTree(unknownEmail.body()).at("/error/code").stringValue());
	}

	@Test
	void refreshRotatesAndReuseIsRejected() throws Exception {
		register("rotate@example.com", "correct-password-1");
		CookieManager jar = (CookieManager) client.cookieHandler().orElseThrow();
		String oldRefresh = jar.getCookieStore().getCookies().stream()
				.filter(c -> c.getName().equals("sp_rt")).findFirst().orElseThrow().getValue();

		HttpResponse<String> refreshed = post("/v1/auth/refresh", Map.of());
		assertThat(refreshed.statusCode()).isEqualTo(204);
		assertThat(get("/v1/auth/me").statusCode()).isEqualTo(200);

		// Replay the now-rotated-away refresh token in a fresh client (simulating theft).
		HttpClient thief = HttpClient.newBuilder().build();
		HttpResponse<String> replay = thief.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/auth/refresh"))
						.header("Cookie", "sp_rt=" + oldRefresh)
						.POST(BodyPublishers.noBody())
						.build(),
				BodyHandlers.ofString());
		assertThat(replay.statusCode()).isEqualTo(401);

		// The legitimate, already-rotated cookie the real client is still holding must now be dead too.
		HttpResponse<String> legitimateRetry = thief.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/auth/refresh"))
						.header("Cookie", "sp_rt=" + jar.getCookieStore().getCookies().stream()
								.filter(c -> c.getName().equals("sp_rt")).findFirst().orElseThrow().getValue())
						.POST(BodyPublishers.noBody())
						.build(),
				BodyHandlers.ofString());
		assertThat(legitimateRetry.statusCode()).isEqualTo(401);
	}

	@Test
	void csrfIsRequiredOnStateChangingRequests() throws Exception {
		register("csrf@example.com", "correct-password-1");

		HttpResponse<String> withoutCsrf =
				patch("/v1/merchants/me", Map.of("name", "New Name", "card_fee_bps", 200, "upi_fee_bps", 0), null);
		assertThat(withoutCsrf.statusCode()).isEqualTo(403);

		CookieManager jar = (CookieManager) client.cookieHandler().orElseThrow();
		String csrf = csrfFromCookieJar(jar);
		HttpResponse<String> withCsrf =
				patch("/v1/merchants/me", Map.of("name", "New Name", "card_fee_bps", 200, "upi_fee_bps", 0), csrf);
		assertThat(withCsrf.statusCode()).isEqualTo(200);
		assertThat(withCsrf.body()).contains("New Name");
		// API contract is snake_case throughout (docs/ARCHITECTURE.md section 7).
		assertThat(withCsrf.body()).contains("\"card_fee_bps\"").contains("\"upi_fee_bps\"");
	}

	@Test
	void loginIsRateLimitedPerEmail() throws Exception {
		String email = "limited@example.com";
		register(email, "correct-password-1");
		HttpClient attacker = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

		int last = 0;
		for (int i = 0; i < 6; i++) {
			HttpResponse<String> attempt = attacker.send(
					HttpRequest.newBuilder(URI.create(base + "/v1/auth/login"))
							.header("Content-Type", "application/json")
							.POST(BodyPublishers.ofString(json.writeValueAsString(Map.of("email", email, "password", "wrong"))))
							.build(),
					BodyHandlers.ofString());
			last = attempt.statusCode();
		}
		assertThat(last).isEqualTo(429);
	}

	@Test
	void eachMerchantSeesOnlyItsOwnProfile() throws Exception {
		HttpClient clientA = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
		HttpClient clientB = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

		registerAs(clientA, "merchantA@example.com", "Merchant A Pvt Ltd");
		registerAs(clientB, "merchantB@example.com", "Merchant B Pvt Ltd");

		String profileA = clientA.send(HttpRequest.newBuilder(URI.create(base + "/v1/merchants/me")).GET().build(),
				BodyHandlers.ofString()).body();
		String profileB = clientB.send(HttpRequest.newBuilder(URI.create(base + "/v1/merchants/me")).GET().build(),
				BodyHandlers.ofString()).body();

		assertThat(profileA).contains("Merchant A Pvt Ltd").doesNotContain("Merchant B Pvt Ltd");
		assertThat(profileB).contains("Merchant B Pvt Ltd").doesNotContain("Merchant A Pvt Ltd");
	}

	private void registerAs(HttpClient httpClient, String email, String businessName) throws Exception {
		HttpResponse<String> response = httpClient.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/auth/register"))
						.header("Content-Type", "application/json")
						.POST(BodyPublishers.ofString(
								json.writeValueAsString(Map.of("business_name", businessName, "email", email,
										"password", "correct-password-1"))))
						.build(),
				BodyHandlers.ofString());
		assertThat(response.statusCode()).isEqualTo(200);
	}
}
