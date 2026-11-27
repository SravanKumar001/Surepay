package com.surepay.webhooks;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * Webhook endpoint management with the real, default {@code allow-local =
 * false} (docs/ROADMAP.md 08.5, 08.6): URL validation, encrypted secrets,
 * rotation, CRUD, cross-merchant isolation and the API-key refusal that
 * the rest of risk configuration already has.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class WebhookEndpointFlowIT {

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
								Map.of("business_name", "Webhooks Co " + email, "email", email,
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

	private HttpResponse<String> patch(HttpClient client, String path, String csrf, Map<String, ?> body)
			throws Exception {
		return client.send(
				HttpRequest.newBuilder(URI.create(base + path))
						.header("Content-Type", "application/json")
						.header("X-CSRF-Token", csrf)
						.method("PATCH", BodyPublishers.ofString(json.writeValueAsString(body)))
						.build(),
				BodyHandlers.ofString());
	}

	private HttpResponse<String> get(HttpClient client, String path) throws Exception {
		return client.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(), BodyHandlers.ofString());
	}

	private HttpResponse<String> createEndpoint(Session s, String url, List<String> events) throws Exception {
		return post(s.client(), "/v1/webhook_endpoints", s.csrf(), Map.of("url", url, "enabled_events", events));
	}

	@Test
	void httpAndPrivateAddressTargetsAreRejectedButHttpsIsAccepted() throws Exception {
		Session s = registerMerchant("webhook-urls@example.com");

		HttpResponse<String> plainHttp = createEndpoint(s, "http://example.com/hook", List.of("payment.succeeded"));
		assertThat(plainHttp.statusCode()).isEqualTo(422);
		assertThat(plainHttp.body()).contains("unsafe_webhook_url");

		HttpResponse<String> loopback = createEndpoint(s, "https://127.0.0.1/hook", List.of("payment.succeeded"));
		assertThat(loopback.statusCode()).isEqualTo(422);
		assertThat(loopback.body()).contains("unsafe_webhook_url");

		HttpResponse<String> ok = createEndpoint(s, "https://example.com/hook", List.of("payment.succeeded"));
		assertThat(ok.statusCode()).isEqualTo(201);
	}

	@Test
	void unknownEventTypesAreRejected() throws Exception {
		Session s = registerMerchant("webhook-events@example.com");
		HttpResponse<String> response =
				createEndpoint(s, "https://example.com/hook", List.of("not.a.real.event"));
		assertThat(response.statusCode()).isEqualTo(422);
	}

	@Test
	void theSecretIsShownOnceAndEncryptedAtRestAndRotationChangesIt() throws Exception {
		Session s = registerMerchant("webhook-secret@example.com");
		HttpResponse<String> created =
				createEndpoint(s, "https://example.com/hook", List.of("payment.succeeded"));
		JsonNode createdBody = json.readTree(created.body());
		String secret1 = createdBody.get("secret").stringValue();
		String id = createdBody.get("id").stringValue();
		assertThat(secret1).isNotBlank();

		byte[] ciphertext = jdbc.sql("select secret_ciphertext from webhook_endpoints where id = :id")
				.param("id", id).query(byte[].class).single();
		assertThat(new String(ciphertext)).doesNotContain(secret1);

		JsonNode list = json.readTree(get(s.client(), "/v1/webhook_endpoints").body());
		assertThat(list.get("data").get(0).has("secret")).isFalse();

		HttpResponse<String> rotated = post(s.client(), "/v1/webhook_endpoints/" + id + "/rotate_secret", s.csrf(),
				Map.of());
		String secret2 = json.readTree(rotated.body()).get("secret").stringValue();
		assertThat(secret2).isNotBlank().isNotEqualTo(secret1);
	}

	@Test
	void updateAndDeleteWork() throws Exception {
		Session s = registerMerchant("webhook-crud@example.com");
		String id = json.readTree(createEndpoint(s, "https://example.com/hook", List.of("payment.succeeded"))
				.body()).get("id").stringValue();

		HttpResponse<String> updated = patch(s.client(), "/v1/webhook_endpoints/" + id, s.csrf(),
				Map.of("url", "https://example.com/hook2", "enabled_events", List.of("refund.succeeded"),
						"enabled", false));
		assertThat(updated.statusCode()).isEqualTo(200);
		JsonNode updatedBody = json.readTree(updated.body());
		assertThat(updatedBody.get("url").stringValue()).isEqualTo("https://example.com/hook2");
		assertThat(updatedBody.get("enabled").booleanValue()).isFalse();

		HttpResponse<String> deleted =
				s.client().send(HttpRequest.newBuilder(URI.create(base + "/v1/webhook_endpoints/" + id))
						.header("X-CSRF-Token", s.csrf()).DELETE().build(), BodyHandlers.ofString());
		assertThat(deleted.statusCode()).isEqualTo(204);

		JsonNode list = json.readTree(get(s.client(), "/v1/webhook_endpoints").body());
		assertThat(list.get("data")).isEmpty();
	}

	@Test
	void merchantIsolationAndApiKeysCannotManageEndpoints() throws Exception {
		Session a = registerMerchant("webhook-isoA@example.com");
		Session b = registerMerchant("webhook-isoB@example.com");
		String id = json.readTree(createEndpoint(a, "https://example.com/hook", List.of("payment.succeeded"))
				.body()).get("id").stringValue();

		HttpResponse<String> crossPatch = patch(b.client(), "/v1/webhook_endpoints/" + id, b.csrf(),
				Map.of("url", "https://example.com/other", "enabled_events", List.of("payment.succeeded"),
						"enabled", true));
		assertThat(crossPatch.statusCode()).isEqualTo(404);

		HttpResponse<String> keyCreated = post(a.client(), "/v1/api_keys", a.csrf(), Map.of("name", "Automation"));
		String secret = json.readTree(keyCreated.body()).get("secret").stringValue();
		HttpClient bearer = HttpClient.newBuilder().build();
		HttpResponse<String> bearerList = bearer.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/webhook_endpoints"))
						.header("Authorization", "Bearer " + secret).GET().build(),
				BodyHandlers.ofString());
		assertThat(bearerList.statusCode()).isEqualTo(403);
	}
}
