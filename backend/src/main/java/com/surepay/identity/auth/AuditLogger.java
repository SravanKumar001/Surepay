package com.surepay.identity.auth;

import tools.jackson.databind.ObjectMapper;
import com.surepay.identity.repo.AuditLogRepository;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Security-relevant events a merchant can read back (docs/PRODUCT.md
 * FR-AUTH.6). Only for events tied to a known merchant; a failed login
 * against an unknown email has no merchant to own the row.
 */
@Component
public class AuditLogger {

	public static final String REGISTERED = "merchant.registered";
	public static final String LOGIN_SUCCEEDED = "login.succeeded";
	public static final String LOGIN_FAILED = "login.failed";
	public static final String LOGGED_OUT = "logout";
	public static final String TOKEN_REFRESHED = "token.refreshed";
	public static final String TOKEN_REUSE_DETECTED = "token.reuse_detected";
	public static final String PROFILE_UPDATED = "merchant.profile_updated";

	private final AuditLogRepository repository;
	private final ObjectMapper objectMapper;

	public AuditLogger(AuditLogRepository repository, ObjectMapper objectMapper) {
		this.repository = repository;
		this.objectMapper = objectMapper;
	}

	public void log(String merchantId, String userId, String eventType, String ipAddress, String userAgent) {
		log(merchantId, userId, eventType, ipAddress, userAgent, Map.of());
	}

	public void log(String merchantId, String userId, String eventType, String ipAddress, String userAgent,
			Map<String, ?> metadata) {
		String json;
		try {
			json = objectMapper.writeValueAsString(metadata);
		} catch (Exception e) {
			json = "{}";
		}
		repository.insert(merchantId, userId, eventType, ipAddress, userAgent, json);
	}
}
