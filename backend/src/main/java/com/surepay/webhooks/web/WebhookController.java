package com.surepay.webhooks.web;

import com.surepay.shared.context.MerchantContext;
import com.surepay.shared.context.MerchantPrincipal;
import com.surepay.shared.web.ApiException;
import com.surepay.shared.web.ListResponse;
import com.surepay.webhooks.WebhookEndpointService;
import com.surepay.webhooks.domain.EventRow;
import com.surepay.webhooks.domain.WebhookDeliveryAttemptRow;
import com.surepay.webhooks.domain.WebhookDeliveryRow;
import com.surepay.webhooks.domain.WebhookEndpointRow;
import com.surepay.webhooks.repo.EventRepository;
import com.surepay.webhooks.repo.WebhookDeliveryAttemptRepository;
import com.surepay.webhooks.repo.WebhookDeliveryRepository;
import jakarta.validation.Valid;
import java.time.Clock;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

/**
 * Webhook endpoints (dashboard-only, like risk configuration), and events
 * and deliveries (readable by API key too, like payments and refunds)
 * (docs/PRODUCT.md FR-WH).
 */
@RestController
public class WebhookController {

	private final WebhookEndpointService endpointService;
	private final EventRepository events;
	private final WebhookDeliveryRepository deliveries;
	private final WebhookDeliveryAttemptRepository attempts;
	private final ObjectMapper json;
	private final Clock clock;

	public WebhookController(WebhookEndpointService endpointService, EventRepository events,
			WebhookDeliveryRepository deliveries, WebhookDeliveryAttemptRepository attempts, ObjectMapper json,
			Clock clock) {
		this.endpointService = endpointService;
		this.events = events;
		this.deliveries = deliveries;
		this.attempts = attempts;
		this.json = json;
		this.clock = clock;
	}

	@GetMapping("/v1/webhook_endpoints")
	public ListResponse<WebhookEndpointResponse> listEndpoints() {
		MerchantPrincipal principal = MerchantContext.requireSession();
		var data = endpointService.list(principal.merchantId()).stream().map(r -> toResponse(r, null)).toList();
		return new ListResponse<>(data, false);
	}

	@PostMapping("/v1/webhook_endpoints")
	@ResponseStatus(HttpStatus.CREATED)
	public WebhookEndpointResponse createEndpoint(@Valid @RequestBody CreateWebhookEndpointRequest body) {
		MerchantPrincipal principal = MerchantContext.requireSession();
		WebhookEndpointService.Created created =
				endpointService.create(principal.merchantId(), body.url(), body.enabledEvents());
		return toResponse(created.row(), created.rawSecret());
	}

	@PatchMapping("/v1/webhook_endpoints/{id}")
	public WebhookEndpointResponse updateEndpoint(@PathVariable String id,
			@Valid @RequestBody UpdateWebhookEndpointRequest body) {
		MerchantPrincipal principal = MerchantContext.requireSession();
		WebhookEndpointRow row = endpointService.update(principal.merchantId(), id, body.url(), body.enabledEvents(),
				body.enabled());
		return toResponse(row, null);
	}

	@DeleteMapping("/v1/webhook_endpoints/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteEndpoint(@PathVariable String id) {
		MerchantPrincipal principal = MerchantContext.requireSession();
		endpointService.delete(principal.merchantId(), id);
	}

	@PostMapping("/v1/webhook_endpoints/{id}/rotate_secret")
	public WebhookEndpointResponse rotateSecret(@PathVariable String id) {
		MerchantPrincipal principal = MerchantContext.requireSession();
		WebhookEndpointService.Created rotated = endpointService.rotateSecret(principal.merchantId(), id);
		return toResponse(rotated.row(), rotated.rawSecret());
	}

	@GetMapping("/v1/events")
	public ListResponse<EventResponse> listEvents(
			@RequestParam(defaultValue = "20") int limit,
			@RequestParam(name = "starting_after", required = false) String startingAfter,
			@RequestParam(name = "payment_id", required = false) String paymentId) {
		MerchantPrincipal principal = MerchantContext.require();
		int pageSize = Math.min(Math.max(limit, 1), 100);
		List<EventRow> rows = events.listForMerchant(principal.merchantId(), paymentId, startingAfter, pageSize + 1);
		boolean hasMore = rows.size() > pageSize;
		var page = (hasMore ? rows.subList(0, pageSize) : rows).stream().map(WebhookController::toResponse).toList();
		return new ListResponse<>(page, hasMore);
	}

	@GetMapping("/v1/webhook_deliveries")
	public ListResponse<WebhookDeliveryResponse> listDeliveries(
			@RequestParam(defaultValue = "20") int limit,
			@RequestParam(name = "starting_after", required = false) String startingAfter,
			@RequestParam(name = "event_id", required = false) String eventId,
			@RequestParam(required = false) String status) {
		MerchantPrincipal principal = MerchantContext.require();
		int pageSize = Math.min(Math.max(limit, 1), 100);
		List<WebhookDeliveryRow> rows =
				deliveries.listForMerchant(principal.merchantId(), eventId, status, startingAfter, pageSize + 1);
		boolean hasMore = rows.size() > pageSize;
		var page = (hasMore ? rows.subList(0, pageSize) : rows).stream().map(r -> toResponse(r, null)).toList();
		return new ListResponse<>(page, hasMore);
	}

	@GetMapping("/v1/webhook_deliveries/{id}")
	public WebhookDeliveryResponse getDelivery(@PathVariable String id) {
		MerchantPrincipal principal = MerchantContext.require();
		WebhookDeliveryRow row = deliveries.findForMerchant(principal.merchantId(), id)
				.orElseThrow(WebhookController::deliveryNotFound);
		List<WebhookDeliveryAttemptRow> rows = attempts.listForDelivery(id);
		return toResponse(row, rows);
	}

	@PostMapping("/v1/webhook_deliveries/{id}/resend")
	public WebhookDeliveryResponse resend(@PathVariable String id) {
		MerchantPrincipal principal = MerchantContext.requireSession();
		if (!deliveries.resend(principal.merchantId(), id, clock.instant())) {
			throw deliveryNotFound();
		}
		return toResponse(deliveries.findForMerchant(principal.merchantId(), id).orElseThrow(), null);
	}

	private WebhookEndpointResponse toResponse(WebhookEndpointRow row, String secret) {
		List<String> enabledEvents = List.of(json.readValue(row.enabledEventsJson(), String[].class));
		return new WebhookEndpointResponse(row.id(), row.url(), enabledEvents, secret, row.enabled(),
				row.createdAt(), row.updatedAt());
	}

	private static EventResponse toResponse(EventRow row) {
		return new EventResponse(row.id(), row.type(), row.objectId(), row.paymentId(), row.dataJson(),
				row.createdAt());
	}

	private WebhookDeliveryResponse toResponse(WebhookDeliveryRow row, List<WebhookDeliveryAttemptRow> attemptRows) {
		List<WebhookDeliveryAttemptResponse> attemptResponses = attemptRows == null ? null
				: attemptRows.stream()
						.map(a -> new WebhookDeliveryAttemptResponse(a.responseStatus(), a.error(), a.durationMs(),
								a.createdAt()))
						.toList();
		return new WebhookDeliveryResponse(row.id(), row.eventId(), row.endpointId(), row.status(),
				row.attemptCount(), row.nextAttemptAt(), attemptResponses, row.createdAt(), row.updatedAt());
	}

	private static ApiException deliveryNotFound() {
		return ApiException.of(HttpStatus.NOT_FOUND, "invalid_request_error", "not_found", "Delivery not found");
	}
}
