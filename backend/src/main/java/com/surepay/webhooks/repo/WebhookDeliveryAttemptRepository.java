package com.surepay.webhooks.repo;

import com.surepay.webhooks.domain.WebhookDeliveryAttemptRow;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class WebhookDeliveryAttemptRepository {

	private static final String COLUMNS = "id, merchant_id, delivery_id, response_status, error, duration_ms, "
			+ "created_at";

	private final JdbcClient jdbc;

	public WebhookDeliveryAttemptRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String merchantId, String deliveryId, Integer responseStatus, String error, int durationMs) {
		jdbc.sql("insert into webhook_delivery_attempts (merchant_id, delivery_id, response_status, error, "
						+ "duration_ms) values (:merchantId, :deliveryId, :responseStatus, :error, :durationMs)")
				.param("merchantId", merchantId).param("deliveryId", deliveryId)
				.param("responseStatus", responseStatus).param("error", error).param("durationMs", durationMs)
				.update();
	}

	public List<WebhookDeliveryAttemptRow> listForDelivery(String deliveryId) {
		return jdbc.sql("select " + COLUMNS + " from webhook_delivery_attempts where delivery_id = :deliveryId "
						+ "order by created_at")
				.param("deliveryId", deliveryId)
				.query(WebhookDeliveryAttemptRow.class)
				.list();
	}
}
