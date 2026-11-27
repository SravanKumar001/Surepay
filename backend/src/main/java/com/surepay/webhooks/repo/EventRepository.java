package com.surepay.webhooks.repo;

import com.surepay.webhooks.domain.EventRow;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class EventRepository {

	private static final String COLUMNS =
			"id, merchant_id, type, object_id, payment_id, data::text as data_json, created_at";

	private final JdbcClient jdbc;

	public EventRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String id, String merchantId, String type, String objectId, String paymentId,
			String dataJson) {
		jdbc.sql("insert into events (id, merchant_id, type, object_id, payment_id, data) "
						+ "values (:id, :merchantId, :type, :objectId, :paymentId, cast(:data as jsonb))")
				.param("id", id).param("merchantId", merchantId).param("type", type).param("objectId", objectId)
				.param("paymentId", paymentId).param("data", dataJson)
				.update();
	}

	public Optional<EventRow> findForMerchant(String merchantId, String id) {
		return jdbc.sql("select " + COLUMNS + " from events where merchant_id = :merchantId and id = :id")
				.param("merchantId", merchantId).param("id", id)
				.query(EventRow.class)
				.optional();
	}

	public List<EventRow> listForMerchant(String merchantId, String paymentId, String startingAfter, int limit) {
		StringBuilder sql = new StringBuilder("select " + COLUMNS + " from events where merchant_id = :merchantId");
		if (paymentId != null) {
			sql.append(" and payment_id = :paymentId");
		}
		if (startingAfter != null) {
			sql.append(" and (created_at, id) < (select created_at, id from events where id = :startingAfter)");
		}
		sql.append(" order by created_at desc, id desc limit :limit");

		JdbcClient.StatementSpec spec = jdbc.sql(sql.toString()).param("merchantId", merchantId).param("limit", limit);
		if (paymentId != null) {
			spec = spec.param("paymentId", paymentId);
		}
		if (startingAfter != null) {
			spec = spec.param("startingAfter", startingAfter);
		}
		return spec.query(EventRow.class).list();
	}
}
