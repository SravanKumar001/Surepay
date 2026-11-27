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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * docs/ROADMAP.md 09.4 / docs/PRODUCT.md NFR-5: with 10,000 payments, an
 * analytics request stays under 500 ms at p95 on a local machine. The
 * 10,000 payments (and their attempts, ledger postings and a sample of
 * refunds) are generated with direct bulk SQL rather than 10,000 real HTTP
 * confirms, so the benchmark measures query performance at that data volume
 * rather than the time to create it; see docs/PROGRESS.md Phase 09 for this
 * decision.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class AnalyticsPerformanceIT {

	private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
	private static final int PAYMENT_COUNT = 10_000;
	private static final long P95_BUDGET_MS = 500;

	@LocalServerPort
	private int port;

	@Autowired
	private org.springframework.data.redis.core.StringRedisTemplate redis;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private PlatformTransactionManager txManager;

	private final ObjectMapper json = new ObjectMapper();
	private String base;

	@BeforeEach
	void setUp() {
		redis.getConnectionFactory().getConnection().serverCommands().flushAll();
		base = "http://localhost:" + port;
	}

	private record Session(HttpClient client, String merchantId) {
	}

	private Session registerMerchant(String email) throws Exception {
		HttpClient client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
		HttpResponse<String> response = client.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/auth/register"))
						.header("Content-Type", "application/json")
						.POST(BodyPublishers.ofString(json.writeValueAsString(
								Map.of("business_name", "Perf Co", "email", email, "password", "correct-password-1"))))
						.build(),
				BodyHandlers.ofString());
		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode me = json.readTree(response.body());
		// Registration also sets a CSRF cookie, unused here since this test issues no unsafe requests.
		((CookieManager) client.cookieHandler().orElseThrow()).getCookieStore().getCookies().stream()
				.filter(c -> c.getName().equals("sp_csrf")).findFirst().map(HttpCookie::getValue).orElseThrow();
		return new Session(client, me.get("merchant_id").stringValue());
	}

	@Test
	void summaryAndTimeseriesStayUnder500MsAt10000Payments() throws Exception {
		Session s = registerMerchant("perf@example.com");
		generatePayments(s.merchantId(), PAYMENT_COUNT);

		LocalDate to = LocalDate.now(KOLKATA);
		LocalDate from = to.minusDays(29);

		// Warm up connection pools and query plans before measuring.
		for (int i = 0; i < 3; i++) {
			summaryRequest(s.client(), from, to);
			timeseriesRequest(s.client(), from, to);
		}

		List<Long> summaryLatencies = measure(() -> summaryRequest(s.client(), from, to), 30);
		List<Long> timeseriesLatencies = measure(() -> timeseriesRequest(s.client(), from, to), 30);

		System.out.println("analytics/summary p95 = " + p95(summaryLatencies) + " ms (budget " + P95_BUDGET_MS + " ms)");
		System.out.println("analytics/timeseries p95 = " + p95(timeseriesLatencies) + " ms (budget " + P95_BUDGET_MS
				+ " ms)");
		assertThat(p95(summaryLatencies)).isLessThan(P95_BUDGET_MS);
		assertThat(p95(timeseriesLatencies)).isLessThan(P95_BUDGET_MS);
	}

	private interface TimedCall {
		int call() throws Exception;
	}

	private List<Long> measure(TimedCall call, int iterations) throws Exception {
		List<Long> latencies = new ArrayList<>(iterations);
		for (int i = 0; i < iterations; i++) {
			long start = System.nanoTime();
			int status = call.call();
			long elapsedMs = (System.nanoTime() - start) / 1_000_000;
			assertThat(status).isEqualTo(200);
			latencies.add(elapsedMs);
		}
		return latencies;
	}

	private static long p95(List<Long> latencies) {
		List<Long> sorted = latencies.stream().sorted().toList();
		int index = Math.max(0, (int) Math.ceil(sorted.size() * 0.95) - 1);
		return sorted.get(index);
	}

	private int summaryRequest(HttpClient client, LocalDate from, LocalDate to) throws Exception {
		return client.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/analytics/summary?from=" + from + "&to=" + to))
						.GET().build(),
				BodyHandlers.discarding()).statusCode();
	}

	private int timeseriesRequest(HttpClient client, LocalDate from, LocalDate to) throws Exception {
		return client.send(
				HttpRequest.newBuilder(URI.create(base + "/v1/analytics/timeseries?from=" + from + "&to=" + to))
						.GET().build(),
				BodyHandlers.discarding()).statusCode();
	}

	/** Bulk-inserts a known volume of succeeded payments, their attempts, ledger postings and some refunds. */
	private void generatePayments(String merchantId, int count) {
		String clearingAccountId = "perf_lac_clearing";
		String payableAccountId = "perf_lac_payable";
		String feeAccountId = "perf_lac_fee";
		jdbcTemplate.update("insert into ledger_accounts (id, merchant_id, code, type, currency) values "
				+ "(?, ?, 'processor_clearing', 'asset', 'INR')", clearingAccountId, merchantId);
		jdbcTemplate.update("insert into ledger_accounts (id, merchant_id, code, type, currency) values "
				+ "(?, ?, 'merchant_payable', 'liability', 'INR')", payableAccountId, merchantId);
		jdbcTemplate.update("insert into ledger_accounts (id, merchant_id, code, type, currency) values "
				+ "(?, ?, 'platform_fee_revenue', 'revenue', 'INR')", feeAccountId, merchantId);

		Instant now = Instant.now();
		List<Object[]> payments = new ArrayList<>(count);
		List<Object[]> attempts = new ArrayList<>(count);
		List<Object[]> transactions = new ArrayList<>(count);
		List<Object[]> entries = new ArrayList<>(count * 3);
		List<Object[]> refunds = new ArrayList<>(count / 10);

		for (int i = 0; i < count; i++) {
			String paymentId = "perf_pay_" + i;
			long amount = 1_000 + (i % 500) * 100;
			boolean card = i % 2 == 0;
			String method = card ? "card" : "upi";
			long fee = card ? amount * 200 / 10_000 : 0;
			Instant succeededAt = now.minusSeconds((long) (i % 30) * 86_400 + (i * 37L) % 86_400);
			Timestamp at = Timestamp.from(succeededAt);

			payments.add(new Object[] {paymentId, merchantId, amount, "succeeded", "api", fee, at, at, at});
			attempts.add(new Object[] {"perf_att_" + i, merchantId, paymentId, method, "fp_" + i, at, at});

			String transactionId = "perf_ltx_" + i;
			transactions.add(new Object[] {transactionId, merchantId, paymentId, paymentId, at});
			entries.add(new Object[] {merchantId, transactionId, clearingAccountId, "debit", amount, at});
			entries.add(new Object[] {merchantId, transactionId, payableAccountId, "credit", amount - fee, at});
			if (fee > 0) {
				entries.add(new Object[] {merchantId, transactionId, feeAccountId, "credit", fee, at});
			}

			if (i % 10 == 0) {
				long refundAmount = Math.max(1, amount / 10);
				Timestamp refundAt = Timestamp.from(succeededAt.plusSeconds(3_600));
				refunds.add(new Object[] {"perf_ref_" + i, merchantId, paymentId, refundAmount, refundAt});
			}
		}

		new TransactionTemplate(txManager).executeWithoutResult(status -> {
			jdbcTemplate.batchUpdate("insert into payments (id, merchant_id, amount, currency, status, source, "
					+ "fee_amount, succeeded_at, created_at, updated_at) "
					+ "values (?, ?, ?, 'INR', ?, ?, ?, ?, ?, ?)", payments);
			jdbcTemplate.batchUpdate("insert into payment_attempts (id, merchant_id, payment_id, method, status, "
					+ "instrument_fingerprint, completed_at, created_at) values (?, ?, ?, ?, 'succeeded', ?, ?, ?)",
					attempts);
			jdbcTemplate.batchUpdate("insert into ledger_transactions (id, merchant_id, source_type, source_id, "
					+ "payment_id, created_at) values (?, ?, 'payment', ?, ?, ?)", transactions);
			jdbcTemplate.batchUpdate("insert into ledger_entries (merchant_id, transaction_id, account_id, "
					+ "direction, amount, currency, created_at) values (?, ?, ?, ?, ?, 'INR', ?)", entries);
			jdbcTemplate.batchUpdate("insert into refunds (id, merchant_id, payment_id, amount, status, created_at) "
					+ "values (?, ?, ?, ?, 'succeeded', ?)", refunds);
		});
	}
}
