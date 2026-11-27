package com.surepay.identity.web;

import com.surepay.identity.auth.ApiKeyService;
import com.surepay.identity.repo.ApiKeyRepository;
import com.surepay.shared.context.MerchantContext;
import com.surepay.shared.context.MerchantPrincipal;
import com.surepay.shared.web.ApiException;
import com.surepay.shared.web.ListResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Named secret keys for API access (docs/PRODUCT.md FR-KEY) — scoped to the authenticated merchant only. */
@RestController
public class ApiKeyController {

	private final ApiKeyService apiKeys;
	private final ApiKeyRepository repository;

	public ApiKeyController(ApiKeyService apiKeys, ApiKeyRepository repository) {
		this.apiKeys = apiKeys;
		this.repository = repository;
	}

	@GetMapping("/v1/api_keys")
	public ListResponse<ApiKeyResponse> list() {
		MerchantPrincipal principal = MerchantContext.require();
		var data = repository.listForMerchant(principal.merchantId()).stream()
				.map(row -> ApiKeyResponse.withoutSecret(
						row.id(), row.name(), row.prefix(), row.last4(), row.lastUsedAt(), row.createdAt()))
				.toList();
		return new ListResponse<>(data, false);
	}

	@PostMapping("/v1/api_keys")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiKeyResponse create(@Valid @RequestBody CreateApiKeyRequest body) {
		MerchantPrincipal principal = MerchantContext.require();
		ApiKeyService.Created created = apiKeys.create(principal.merchantId(), body.name());
		var row = created.row();
		return new ApiKeyResponse(
				row.id(), row.name(), row.prefix(), row.last4(), created.rawSecret(), row.lastUsedAt(),
				row.createdAt());
	}

	@DeleteMapping("/v1/api_keys/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void revoke(@PathVariable String id) {
		MerchantPrincipal principal = MerchantContext.require();
		if (!repository.revoke(principal.merchantId(), id)) {
			throw ApiException.of(HttpStatus.NOT_FOUND, "invalid_request_error", "not_found", "API key not found");
		}
	}
}
