package com.surepay.webhooks;

import com.surepay.webhooks.domain.EventRow;
import com.surepay.webhooks.domain.WebhookDeliveryRow;
import com.surepay.webhooks.domain.WebhookEndpointRow;
import com.surepay.webhooks.repo.EventRepository;
import com.surepay.webhooks.repo.WebhookDeliveryAttemptRepository;
import com.surepay.webhooks.repo.WebhookDeliveryRepository;
import com.surepay.webhooks.repo.WebhookEndpointRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.fasterxml.jackson.annotation.JsonRawValue;
import tools.jackson.databind.ObjectMapper;

/**
 * Claims due deliveries and sends them (docs/ARCHITECTURE.md section 6
 * "Webhook delivery"). The claim (row lock, lease, commit) and the HTTP
 * send are deliberately separate transactions: no transaction is ever open
 * during the network call, and a crash mid-send simply leaves the lease to
 * expire, so another tick redelivers it rather than losing it
 * (docs/ROADMAP.md 08.4).
 */
@Component
public class WebhookDeliveryWorker {

	static final int MAX_ATTEMPTS = 6;
	private static final int BATCH_SIZE = 20;
	private static final Duration LEASE = Duration.ofSeconds(30);
	private static final Duration[] RETRY_DELAYS = {
			Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30), Duration.ofHours(2),
			Duration.ofHours(12),
	};

	private final WebhookDeliveryRepository deliveries;
	private final WebhookEndpointRepository endpoints;
	private final EventRepository events;
	private final WebhookDeliveryAttemptRepository attempts;
	private final WebhookEndpointService endpointService;
	private final WebhookSender sender;
	private final ObjectMapper json;
	private final Clock clock;
	private final boolean schedulerEnabled;

	public WebhookDeliveryWorker(WebhookDeliveryRepository deliveries, WebhookEndpointRepository endpoints,
			EventRepository events, WebhookDeliveryAttemptRepository attempts, WebhookEndpointService endpointService,
			WebhookSender sender, ObjectMapper json, Clock clock,
			@Value("${surepay.webhooks.delivery-worker-enabled:true}") boolean schedulerEnabled) {
		this.deliveries = deliveries;
		this.endpoints = endpoints;
		this.events = events;
		this.attempts = attempts;
		this.endpointService = endpointService;
		this.sender = sender;
		this.json = json;
		this.clock = clock;
		this.schedulerEnabled = schedulerEnabled;
	}

	/**
	 * The real {@code @Scheduled} trigger, off in tests ({@code
	 * surepay.webhooks.delivery-worker-enabled=false}) so a test's own
	 * direct call to {@link #deliverDue()} is the only thing driving
	 * delivery, never racing a background tick using the same controllable
	 * clock.
	 */
	@Scheduled(fixedDelay = 5000)
	public void scheduledDeliverDue() {
		if (schedulerEnabled) {
			deliverDue();
		}
	}

	public void deliverDue() {
		for (String id : claimDue()) {
			deliverOne(id);
		}
	}

	@Transactional
	List<String> claimDue() {
		Instant now = clock.instant();
		List<String> ids = deliveries.findDueIds(BATCH_SIZE, now);
		deliveries.lease(ids, now.plus(LEASE));
		return ids;
	}

	/** One delivery, fully outside any transaction while the HTTP call is in flight. */
	void deliverOne(String deliveryId) {
		WebhookDeliveryRow delivery = deliveries.findById(deliveryId).orElse(null);
		if (delivery == null) {
			return;
		}
		EventRow event = events.findForMerchant(delivery.merchantId(), delivery.eventId()).orElse(null);
		WebhookEndpointRow endpoint = endpoints.findForMerchant(delivery.merchantId(), delivery.endpointId())
				.orElse(null);
		if (event == null || endpoint == null || !endpoint.enabled()) {
			recordOutcome(deliveryId, new WebhookSender.Result(null, "endpoint no longer deliverable", 0));
			return;
		}

		String secret = endpointService.decryptSecret(endpoint);
		String body = bodyFor(event);
		String signature = WebhookSigner.header(secret, clock.instant().getEpochSecond(), body);
		WebhookSender.Result result = sender.send(endpoint.url(), body, signature);
		recordOutcome(deliveryId, result);
	}

	@Transactional
	void recordOutcome(String deliveryId, WebhookSender.Result result) {
		WebhookDeliveryRow delivery = deliveries.findById(deliveryId).orElse(null);
		if (delivery == null) {
			return;
		}
		attempts.insert(delivery.merchantId(), deliveryId, result.statusCode(), result.error(),
				result.durationMs());
		int attemptCount = delivery.attemptCount() + 1;
		if (result.succeeded()) {
			deliveries.markSucceeded(deliveryId, attemptCount);
		} else if (attemptCount >= MAX_ATTEMPTS) {
			deliveries.markFinalFailure(deliveryId, attemptCount);
		} else {
			deliveries.markFailedAttempt(deliveryId, attemptCount, clock.instant().plus(RETRY_DELAYS[attemptCount - 1]));
		}
	}

	private String bodyFor(EventRow event) {
		return json.writeValueAsString(new WebhookBody(event.id(), event.type(), event.createdAt(),
				new WebhookBody.Data(event.dataJson())));
	}

	private record WebhookBody(String id, String type, Instant createdAt, Data data) {
		record Data(@JsonRawValue String object) {
		}
	}
}
