package com.surepay.identity;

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
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * API keys (docs/PRODUCT.md FR-KEY; docs/ROADMAP.md 04.8): hashed at rest,
 * the secret shown once, bearer auth with no CSRF, revocation and
 * cross-merchant isolation.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class ApiKeyFlowIT {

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

	private record Session(HttpClient client, String csrf) {
	}

	private Session registerMerchant(String email) throws Exception {
		HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
		HttpResponse<String> response = client.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/auth/register"))
						.header("Content-Type", "application/json")
						.POST(BodyPublishers.ofString(json.writeValueAsString(
								Map.of("business_name", "Keys Co " + email, "email", email,
										"password", "correct-password-1"))))
						.build(),
				BodyHandlers.ofString());
		assertThat(response.statusCode()).isEqualTo(200);
		String csrf = ((CookieManager) client.cookieHandler().orElseThrow()).getCookieStore().getCookies().stream()
				.filter(c -> c.getName().equals("sp_csrf")).findFirst().map(HttpCookie::getValue).orElseThrow();
		return new Session(client, csrf);
	}

	private HttpResponse<String> createKey(Session s, String name) throws Exception {
		return s.client().send(
				HttpRequest.newBuilder(URI.create(base + "/v1/api_keys"))
						.header("Content-Type", "application/json")
						.header("X-CSRF-Token", s.csrf())
						.POST(BodyPublishers.ofString(json.writeValueAsString(Map.of("name", name))))
						.build(),
				BodyHandlers.ofString());
	}

	@Test
	void createdKeyShowsTheSecretOnceAndIsHashedAtRest() throws Exception {
		Session s = registerMerchant("keys-create@example.com");
		HttpResponse<String> created = createKey(s, "Primary key");
		assertThat(created.statusCode()).isEqualTo(201);
		JsonNode body = json.readTree(created.body());
		String secret = body.get("secret").stringValue();
		assertThat(secret).startsWith("sk_test_");

		long storedAsPlaintext = jdbc.sql("select count(*) from api_keys where secret_hash = :secret")
				.param("secret", secret).query(Long.class).single();
		assertThat(storedAsPlaintext).isZero();
		String hash = jdbc.sql("select secret_hash from api_keys where id = :id")
				.param("id", body.get("id").stringValue()).query(String.class).single();
		assertThat(hash).hasSize(64); // hex SHA-256, not the raw secret

		JsonNode list = json.readTree(s.client().send(
				HttpRequest.newBuilder(URI.create(base + "/v1/api_keys")).GET().build(), BodyHandlers.ofString())
				.body());
		assertThat(list.get("data").get(0).has("secret")).isFalse();
	}

	@Test
	void theKeyAuthenticatesApiCallsWithNoCsrfAndIsRejectedOnceRevoked() throws Exception {
		Session s = registerMerchant("keys-auth@example.com");
		JsonNode created = json.readTree(createKey(s, "Integration").body());
		String secret = created.get("secret").stringValue();
		String keyId = created.get("id").stringValue();

		HttpClient bearerOnly = HttpClient.newBuilder().build(); // no cookies, no CSRF token at all
		HttpResponse<String> authed = bearerOnly.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/payments"))
						.header("Authorization", "Bearer " + secret)
						.GET().build(),
				BodyHandlers.ofString());
		assertThat(authed.statusCode()).isEqualTo(200);

		HttpResponse<String> revoke = s.client().send(
				HttpRequest.newBuilder(URI.create(base + "/v1/api_keys/" + keyId))
						.header("X-CSRF-Token", s.csrf())
						.DELETE().build(),
				BodyHandlers.ofString());
		assertThat(revoke.statusCode()).isEqualTo(204);

		HttpResponse<String> afterRevoke = bearerOnly.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/payments"))
						.header("Authorization", "Bearer " + secret)
						.GET().build(),
				BodyHandlers.ofString());
		assertThat(afterRevoke.statusCode()).isEqualTo(401);
	}

	@Test
	void aKeyCanCreateAPaymentUsingIdempotency() throws Exception {
		Session s = registerMerchant("keys-create-payment@example.com");
		String secret = json.readTree(createKey(s, "Create payments").body()).get("secret").stringValue();

		HttpClient bearer = HttpClient.newBuilder().build();
		HttpResponse<String> create = bearer.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/payments"))
						.header("Authorization", "Bearer " + secret)
						.header("Content-Type", "application/json")
						.header("Idempotency-Key", UUID.randomUUID().toString())
						.POST(BodyPublishers.ofString(json.writeValueAsString(Map.of("amount", 5_000))))
						.build(),
				BodyHandlers.ofString());
		assertThat(create.statusCode()).isEqualTo(200);
	}

	@Test
	void merchantACannotSeeOrRevokeMerchantBsKeys() throws Exception {
		Session a = registerMerchant("keysA@example.com");
		Session b = registerMerchant("keysB@example.com");
		String keyIdB = json.readTree(createKey(b, "B's key").body()).get("id").stringValue();

		HttpResponse<String> revokeFromA = a.client().send(
				HttpRequest.newBuilder(URI.create(base + "/v1/api_keys/" + keyIdB))
						.header("X-CSRF-Token", a.csrf())
						.DELETE().build(),
				BodyHandlers.ofString());
		assertThat(revokeFromA.statusCode()).isEqualTo(404);

		JsonNode listA = json.readTree(a.client().send(
				HttpRequest.newBuilder(URI.create(base + "/v1/api_keys")).GET().build(), BodyHandlers.ofString())
				.body());
		assertThat(listA.get("data")).isEmpty();
	}
}
