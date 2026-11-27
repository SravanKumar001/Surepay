package com.surepay.webhooks.repo;

import com.surepay.webhooks.domain.WebhookEndpointRow;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class WebhookEndpointRepository {

	private static final String COLUMNS = "id, merchant_id, url, enabled_events::text as enabled_events_json, "
			+ "secret_ciphertext, secret_nonce, enabled, deleted_at, created_at, updated_at";

	private final JdbcClient jdbc;

	public WebhookEndpointRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String id, String merchantId, String url, String enabledEventsJson, byte[] secretCiphertext,
			byte[] secretNonce) {
		jdbc.sql("insert into webhook_endpoints (id, merchant_id, url, enabled_events, secret_ciphertext, "
						+ "secret_nonce) values (:id, :merchantId, :url, cast(:enabledEvents as jsonb), "
						+ ":secretCiphertext, :secretNonce)")
				.param("id", id).param("merchantId", merchantId).param("url", url)
				.param("enabledEvents", enabledEventsJson).param("secretCiphertext", secretCiphertext)
				.param("secretNonce", secretNonce)
				.update();
	}

	public Optional<WebhookEndpointRow> findForMerchant(String merchantId, String id) {
		return jdbc.sql("select " + COLUMNS + " from webhook_endpoints where merchant_id = :merchantId "
						+ "and id = :id and deleted_at is null")
				.param("merchantId", merchantId).param("id", id)
				.query(WebhookEndpointRow.class)
				.optional();
	}

	public List<WebhookEndpointRow> listForMerchant(String merchantId) {
		return jdbc.sql("select " + COLUMNS + " from webhook_endpoints where merchant_id = :merchantId "
						+ "and deleted_at is null order by created_at desc, id desc")
				.param("merchantId", merchantId)
				.query(WebhookEndpointRow.class)
				.list();
	}

	/** Active endpoints subscribed to this event type, across all merchants the caller already scoped to. */
	public List<WebhookEndpointRow> listSubscribed(String merchantId, String eventType) {
		return jdbc.sql("select " + COLUMNS + " from webhook_endpoints where merchant_id = :merchantId "
						+ "and deleted_at is null and enabled and enabled_events @> cast(:eventType as jsonb)")
				.param("merchantId", merchantId).param("eventType", "[\"" + eventType + "\"]")
				.query(WebhookEndpointRow.class)
				.list();
	}

	public void update(String merchantId, String id, String url, String enabledEventsJson, boolean enabled) {
		jdbc.sql("update webhook_endpoints set url = :url, enabled_events = cast(:enabledEvents as jsonb), "
						+ "enabled = :enabled, updated_at = now() where merchant_id = :merchantId and id = :id "
						+ "and deleted_at is null")
				.param("merchantId", merchantId).param("id", id).param("url", url)
				.param("enabledEvents", enabledEventsJson).param("enabled", enabled)
				.update();
	}

	public void rotateSecret(String merchantId, String id, byte[] secretCiphertext, byte[] secretNonce) {
		jdbc.sql("update webhook_endpoints set secret_ciphertext = :secretCiphertext, secret_nonce = :secretNonce, "
						+ "updated_at = now() where merchant_id = :merchantId and id = :id and deleted_at is null")
				.param("merchantId", merchantId).param("id", id).param("secretCiphertext", secretCiphertext)
				.param("secretNonce", secretNonce)
				.update();
	}

	public boolean softDelete(String merchantId, String id) {
		int rows = jdbc.sql("update webhook_endpoints set deleted_at = now(), updated_at = now() "
						+ "where merchant_id = :merchantId and id = :id and deleted_at is null")
				.param("merchantId", merchantId).param("id", id)
				.update();
		return rows == 1;
	}
}
