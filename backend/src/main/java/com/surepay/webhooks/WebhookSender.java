package com.surepay.webhooks;

import java.io.IOException;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.springframework.stereotype.Component;

/**
 * Sends one signed webhook POST and discards the response body
 * (docs/ARCHITECTURE.md section 6 "Webhook delivery"): the status code is
 * all that decides success, and nothing from the receiver's response is
 * ever stored or trusted beyond that.
 */
@Component
class WebhookSender {

	record Result(Integer statusCode, String error, int durationMs) {

		boolean succeeded() {
			return statusCode != null && statusCode >= 200 && statusCode < 300;
		}
	}

	private final CloseableHttpClient client;

	WebhookSender(CloseableHttpClient client) {
		this.client = client;
	}

	Result send(String url, String rawBody, String signatureHeader) {
		long start = System.nanoTime();
		HttpPost request = new HttpPost(url);
		request.setHeader("SurePay-Signature", signatureHeader);
		request.setEntity(new StringEntity(rawBody, ContentType.APPLICATION_JSON));
		try (ClassicHttpResponse response = client.execute(request)) {
			int status = response.getCode();
			EntityUtils.consume(response.getEntity());
			return new Result(status, null, elapsedMs(start));
		} catch (IOException e) {
			return new Result(null, e.getClass().getSimpleName() + ": " + e.getMessage(), elapsedMs(start));
		}
	}

	private static int elapsedMs(long startNanos) {
		return (int) ((System.nanoTime() - startNanos) / 1_000_000);
	}
}
