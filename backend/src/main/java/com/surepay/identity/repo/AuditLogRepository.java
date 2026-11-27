package com.surepay.identity.repo;

import com.surepay.identity.domain.AuditLogRow;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AuditLogRepository {

	private final JdbcClient jdbc;

	public AuditLogRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public void insert(String merchantId, String userId, String eventType, String ipAddress, String userAgent,
			String metadataJson) {
		jdbc.sql("insert into audit_log (merchant_id, user_id, event_type, ip_address, user_agent, metadata) "
						+ "values (:merchantId, :userId, :eventType, :ipAddress, :userAgent, cast(:metadata as jsonb))")
				.param("merchantId", merchantId)
				.param("userId", userId)
				.param("eventType", eventType)
				.param("ipAddress", ipAddress)
				.param("userAgent", userAgent)
				.param("metadata", metadataJson)
				.update();
	}

	/** Newest first, scoped to one merchant (isolation: never filtered by request input). */
	public List<AuditLogRow> listForMerchant(String merchantId, long beforeId, int limit) {
		return jdbc.sql("select id, merchant_id, user_id, event_type, ip_address, user_agent, "
						+ "metadata::text as metadata_json, created_at from audit_log "
						+ "where merchant_id = :merchantId and id < :beforeId "
						+ "order by id desc limit :limit")
				.param("merchantId", merchantId)
				.param("beforeId", beforeId)
				.param("limit", limit)
				.query(AuditLogRow.class)
				.list();
	}
}
