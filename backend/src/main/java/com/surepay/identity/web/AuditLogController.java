package com.surepay.identity.web;

import com.surepay.identity.repo.AuditLogRepository;
import com.surepay.shared.context.MerchantContext;
import com.surepay.shared.context.MerchantPrincipal;
import com.surepay.shared.web.ListResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** A merchant's own audit trail (docs/PRODUCT.md FR-AUTH.6) — never another merchant's. */
@RestController
public class AuditLogController {

	private final AuditLogRepository repository;

	public AuditLogController(AuditLogRepository repository) {
		this.repository = repository;
	}

	@GetMapping("/v1/audit_log")
	public ListResponse<AuditLogEntryResponse> list(
			@RequestParam(defaultValue = "20") int limit,
			@RequestParam(name = "starting_before", defaultValue = "9223372036854775807") long startingBefore) {
		MerchantPrincipal principal = MerchantContext.require();
		int pageSize = Math.min(Math.max(limit, 1), 100);
		var rows = repository.listForMerchant(principal.merchantId(), startingBefore, pageSize + 1);
		boolean hasMore = rows.size() > pageSize;
		var page = (hasMore ? rows.subList(0, pageSize) : rows).stream()
				.map(r -> new AuditLogEntryResponse(r.id(), r.eventType(), r.ipAddress(), r.userAgent(),
						r.metadataJson(), r.createdAt()))
				.toList();
		return new ListResponse<>(page, hasMore);
	}
}
