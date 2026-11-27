package com.surepay.identity.web;

import com.surepay.identity.Role;
import com.surepay.identity.auth.AuditLogger;
import com.surepay.identity.repo.MerchantRepository;
import com.surepay.shared.context.MerchantContext;
import com.surepay.shared.context.MerchantPrincipal;
import com.surepay.shared.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The merchant's own profile: view and update business name and fee rates. */
@RestController
@RequestMapping("/v1/merchants/me")
public class MerchantController {

	private final MerchantRepository merchants;
	private final AuditLogger auditLog;

	public MerchantController(MerchantRepository merchants, AuditLogger auditLog) {
		this.merchants = merchants;
		this.auditLog = auditLog;
	}

	@GetMapping
	public MerchantProfileResponse get() {
		MerchantPrincipal principal = MerchantContext.require();
		var row = merchants.findById(principal.merchantId())
				.orElseThrow(() -> ApiException.of(HttpStatus.NOT_FOUND, "invalid_request_error", "not_found",
						"Merchant not found"));
		return new MerchantProfileResponse(row.id(), row.name(), row.cardFeeBps(), row.upiFeeBps(), row.createdAt());
	}

	@PatchMapping
	public MerchantProfileResponse update(@Valid @RequestBody UpdateMerchantProfileRequest body,
			HttpServletRequest request) {
		MerchantPrincipal principal = MerchantContext.requireRole(Role.OWNER.value());
		merchants.updateProfile(principal.merchantId(), body.name(), body.cardFeeBps(), body.upiFeeBps());
		auditLog.log(principal.merchantId(), principal.userId(), AuditLogger.PROFILE_UPDATED,
				request.getRemoteAddr(), request.getHeader("User-Agent"));
		var row = merchants.findById(principal.merchantId()).orElseThrow();
		return new MerchantProfileResponse(row.id(), row.name(), row.cardFeeBps(), row.upiFeeBps(), row.createdAt());
	}
}
