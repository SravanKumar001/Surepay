package com.surepay.webhooks;

import com.surepay.shared.id.EncryptionKeyProvider;
import com.surepay.shared.id.IdGenerator;
import com.surepay.shared.id.SecureToken;
import com.surepay.shared.web.ApiException;
import com.surepay.webhooks.domain.WebhookEndpointRow;
import com.surepay.webhooks.repo.WebhookEndpointRepository;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Webhook endpoint management (docs/PRODUCT.md FR-WH.1, FR-WH.3):
 * registration, event subscriptions and the one-time secret. All
 * dashboard-only (docs/ROADMAP.md 08 follows the same session-only pattern
 * as risk configuration).
 */
@Service
public class WebhookEndpointService {

	static final Set<String> EVENT_TYPES = Set.of(
			"payment.succeeded", "payment.failed", "payment.canceled", "refund.succeeded", "risk.flagged");
	private static final int SECRET_BYTES = 32;

	private final WebhookEndpointRepository endpoints;
	private final EncryptionKeyProvider encryption;
	private final ObjectMapper json;
	private final boolean allowLocal;

	public WebhookEndpointService(WebhookEndpointRepository endpoints, EncryptionKeyProvider encryption,
			ObjectMapper json, @Value("${surepay.webhooks.allow-local}") boolean allowLocal) {
		this.endpoints = endpoints;
		this.encryption = encryption;
		this.json = json;
		this.allowLocal = allowLocal;
	}

	public record Created(WebhookEndpointRow row, String rawSecret) {
	}

	@Transactional
	public Created create(String merchantId, String url, List<String> enabledEvents) {
		validateUrl(url);
		validateEventTypes(enabledEvents);
		String id = IdGenerator.next("we");
		String rawSecret = SecureToken.generate(SECRET_BYTES);
		EncryptionKeyProvider.Encrypted encrypted = encryption.encrypt(rawSecret);
		endpoints.insert(id, merchantId, url, json.writeValueAsString(enabledEvents), encrypted.ciphertext(),
				encrypted.nonce());
		return new Created(endpoints.findForMerchant(merchantId, id).orElseThrow(), rawSecret);
	}

	public WebhookEndpointRow get(String merchantId, String id) {
		return endpoints.findForMerchant(merchantId, id).orElseThrow(WebhookEndpointService::notFound);
	}

	public List<WebhookEndpointRow> list(String merchantId) {
		return endpoints.listForMerchant(merchantId);
	}

	@Transactional
	public WebhookEndpointRow update(String merchantId, String id, String url, List<String> enabledEvents,
			boolean enabled) {
		if (endpoints.findForMerchant(merchantId, id).isEmpty()) {
			throw notFound();
		}
		validateUrl(url);
		validateEventTypes(enabledEvents);
		endpoints.update(merchantId, id, url, json.writeValueAsString(enabledEvents), enabled);
		return endpoints.findForMerchant(merchantId, id).orElseThrow();
	}

	@Transactional
	public Created rotateSecret(String merchantId, String id) {
		WebhookEndpointRow existing = endpoints.findForMerchant(merchantId, id)
				.orElseThrow(WebhookEndpointService::notFound);
		String rawSecret = SecureToken.generate(SECRET_BYTES);
		EncryptionKeyProvider.Encrypted encrypted = encryption.encrypt(rawSecret);
		endpoints.rotateSecret(merchantId, id, encrypted.ciphertext(), encrypted.nonce());
		return new Created(endpoints.findForMerchant(merchantId, id).orElseThrow(), rawSecret);
	}

	@Transactional
	public void delete(String merchantId, String id) {
		if (!endpoints.softDelete(merchantId, id)) {
			throw notFound();
		}
	}

	String decryptSecret(WebhookEndpointRow endpoint) {
		return encryption.decrypt(endpoint.secretCiphertext(), endpoint.secretNonce());
	}

	private void validateEventTypes(List<String> enabledEvents) {
		if (enabledEvents == null || enabledEvents.isEmpty()) {
			throw ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "validation_error",
					"enabled_events must not be empty", "enabled_events");
		}
		for (String type : enabledEvents) {
			if (!EVENT_TYPES.contains(type)) {
				throw ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "validation_error",
						"\"" + type + "\" is not a known event type", "enabled_events");
			}
		}
	}

	/** docs/PRODUCT.md FR-WH.1: HTTPS endpoints; plain HTTP and local addresses only in local development. */
	private void validateUrl(String url) {
		URI uri;
		try {
			uri = new URI(url);
		} catch (URISyntaxException e) {
			throw unsafeUrl();
		}
		boolean schemeOk = "https".equals(uri.getScheme()) || (allowLocal && "http".equals(uri.getScheme()));
		if (!schemeOk || uri.getHost() == null) {
			throw unsafeUrl();
		}
		try {
			SsrfGuard.checkHost(uri.getHost(), allowLocal);
		} catch (UnknownHostException e) {
			throw unsafeUrl();
		}
	}

	private static ApiException unsafeUrl() {
		return ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "unsafe_webhook_url",
				"This URL is not a webhook target this app can deliver to", "url");
	}

	private static ApiException notFound() {
		return ApiException.of(HttpStatus.NOT_FOUND, "invalid_request_error", "not_found",
				"Webhook endpoint not found");
	}
}
