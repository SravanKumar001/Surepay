package com.surepay.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.surepay.TestcontainersConfiguration;
import com.surepay.shared.id.IdGenerator;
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
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * GET /v1/balance and GET /v1/ledger/transactions over real HTTP
 * (docs/ARCHITECTURE.md section 7; docs/ROADMAP.md 03's "balance and
 * history API"), including merchant isolation (G2).
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class LedgerEndpointsIT {

	@LocalServerPort
	private int port;

	@Autowired
	private LedgerPostingService postingService;

	@Autowired
	private org.springframework.data.redis.core.StringRedisTemplate redis;

	@Autowired
	private JdbcClient jdbc;

	private final ObjectMapper json = new ObjectMapper();
	private String base;

	@BeforeEach
	void setUp() {
		redis.getConnectionFactory().getConnection().serverCommands().flushAll();
		base = "http://localhost:" + port;
	}

	/** ledger_transactions.payment_id has a real foreign key since Phase 04. */
	private String insertPayment(String merchantId, long amount) {
		String id = IdGenerator.next("pay");
		jdbc.sql("insert into payments (id, merchant_id, amount, currency, status) "
						+ "values (:id, :merchantId, :amount, 'INR', 'requires_payment_method')")
				.param("id", id).param("merchantId", merchantId).param("amount", amount)
				.update();
		return id;
	}

	private record Session(HttpClient client, String merchantId) {
	}

	private Session registerMerchant(String email) throws Exception {
		HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
		HttpResponse<String> response = client.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/auth/register"))
						.header("Content-Type", "application/json")
						.POST(BodyPublishers.ofString(json.writeValueAsString(
								Map.of("business_name", "Ledger Co " + email, "email", email,
										"password", "correct-password-1"))))
						.build(),
				BodyHandlers.ofString());
		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode me = json.readTree(response.body());
		return new Session(client, me.get("merchant_id").stringValue());
	}

	private HttpResponse<String> get(HttpClient client, String path) throws Exception {
		return client.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(), BodyHandlers.ofString());
	}

	@Test
	void balanceReflectsPostedLedgerEntries() throws Exception {
		Session merchant = registerMerchant("balance@example.com");
		String paymentId = insertPayment(merchant.merchantId(), 10_000);
		postingService.post(merchant.merchantId(), SourceType.PAYMENT, paymentId, paymentId, 10_000, 200, "card");

		JsonNode balance = json.readTree(get(merchant.client(), "/v1/balance").body());
		assertThat(balance.get("currency").stringValue()).isEqualTo("INR");
		assertThat(balance.get("amount").longValue()).isEqualTo(9_800);

		String refundId = IdGenerator.next("re");
		postingService.post(merchant.merchantId(), SourceType.REFUND, refundId, paymentId, 4_000, 0, "refund");
		JsonNode afterRefund = json.readTree(get(merchant.client(), "/v1/balance").body());
		assertThat(afterRefund.get("amount").longValue()).isEqualTo(5_800);
	}

	@Test
	void transactionHistoryIncludesEntriesAndFiltersByPayment() throws Exception {
		Session merchant = registerMerchant("history@example.com");
		String paymentId = insertPayment(merchant.merchantId(), 2_000);
		String otherPaymentId = insertPayment(merchant.merchantId(), 3_000);
		postingService.post(merchant.merchantId(), SourceType.PAYMENT, paymentId, paymentId, 2_000, 0, null);
		String refundId = IdGenerator.next("re");
		postingService.post(merchant.merchantId(), SourceType.REFUND, refundId, paymentId, 1_000, 0, null);
		postingService.post(merchant.merchantId(), SourceType.PAYMENT, otherPaymentId, otherPaymentId, 3_000, 0, null);

		JsonNode all = json.readTree(get(merchant.client(), "/v1/ledger/transactions").body());
		assertThat(all.get("data")).hasSize(3);

		JsonNode filtered =
				json.readTree(get(merchant.client(), "/v1/ledger/transactions?payment_id=" + paymentId).body());
		assertThat(filtered.get("data")).hasSize(2);
		JsonNode entries = filtered.get("data").get(0).get("entries");
		assertThat(entries.size()).isGreaterThanOrEqualTo(2);
		assertThat(entries.get(0).has("account")).isTrue();
	}

	@Test
	void eachMerchantSeesOnlyItsOwnBalanceAndHistory() throws Exception {
		Session merchantA = registerMerchant("ledgerA@example.com");
		Session merchantB = registerMerchant("ledgerB@example.com");
		String paymentA = insertPayment(merchantA.merchantId(), 5_000);
		postingService.post(merchantA.merchantId(), SourceType.PAYMENT, paymentA, paymentA, 5_000, 0, null);

		JsonNode balanceA = json.readTree(get(merchantA.client(), "/v1/balance").body());
		JsonNode balanceB = json.readTree(get(merchantB.client(), "/v1/balance").body());
		assertThat(balanceA.get("amount").longValue()).isEqualTo(5_000);
		assertThat(balanceB.get("amount").longValue()).isZero();

		JsonNode historyB = json.readTree(get(merchantB.client(), "/v1/ledger/transactions").body());
		assertThat(historyB.get("data")).isEmpty();
	}

	@Test
	void unauthenticatedRequestsAreRejected() throws Exception {
		HttpClient anonymous = HttpClient.newBuilder().build();
		assertThat(get(anonymous, "/v1/balance").statusCode()).isEqualTo(401);
		assertThat(get(anonymous, "/v1/ledger/transactions").statusCode()).isEqualTo(401);
	}
}
