package com.surepay.webhooks;

import com.surepay.shared.id.IdGenerator;
import com.surepay.webhooks.domain.WebhookEndpointRow;
import com.surepay.webhooks.repo.EventRepository;
import com.surepay.webhooks.repo.WebhookDeliveryRepository;
import com.surepay.webhooks.repo.WebhookEndpointRepository;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Records one event and enqueues a delivery for every one of the merchant's
 * endpoints subscribed to it — a transactional outbox (docs/ARCHITECTURE.md
 * section 6 "Webhook delivery"): called only from a plain
 * {@code @EventListener} on the same thread as the business transaction
 * that published the domain event, so the event row commits or rolls back
 * with it (docs/ROADMAP.md 08.2).
 */
@Service
public class WebhookEventService {

	private final EventRepository events;
	private final WebhookEndpointRepository endpoints;
	private final WebhookDeliveryRepository deliveries;
	private final ObjectMapper json;
	private final Clock clock;

	public WebhookEventService(EventRepository events, WebhookEndpointRepository endpoints,
			WebhookDeliveryRepository deliveries, ObjectMapper json, Clock clock) {
		this.events = events;
		this.endpoints = endpoints;
		this.deliveries = deliveries;
		this.json = json;
		this.clock = clock;
	}

	@Transactional
	public void record(String merchantId, String type, String objectId, String paymentId, Object dataObject) {
		String eventId = IdGenerator.next("evt");
		events.insert(eventId, merchantId, type, objectId, paymentId, json.writeValueAsString(dataObject));
		for (WebhookEndpointRow endpoint : endpoints.listSubscribed(merchantId, type)) {
			deliveries.insert(IdGenerator.next("whd"), merchantId, eventId, endpoint.id(), clock.instant());
		}
	}
}
