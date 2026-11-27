package com.surepay.checkout;

import com.surepay.checkout.domain.CheckoutSessionRow;
import com.surepay.checkout.domain.PaymentLinkRow;
import com.surepay.checkout.repo.CheckoutSessionRepository;
import com.surepay.checkout.repo.PaymentLinkRepository;
import com.surepay.payments.PaymentService;
import com.surepay.payments.domain.PaymentRow;
import com.surepay.shared.id.IdGenerator;
import com.surepay.shared.id.SecureToken;
import com.surepay.shared.web.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The merchant-authenticated half of checkout: creating sessions and managing payment links. */
@Service
public class CheckoutService {

	static final Duration SESSION_TTL = Duration.ofMinutes(30);
	private static final Pattern LOCALHOST_URL = Pattern.compile("^http://localhost(:\\d+)?(/.*)?$");

	private final PaymentLinkRepository links;
	private final CheckoutSessionRepository sessions;
	private final PaymentService paymentService;
	private final String publicBaseUrl;

	public CheckoutService(PaymentLinkRepository links, CheckoutSessionRepository sessions,
			PaymentService paymentService, @Value("${surepay.public-base-url}") String publicBaseUrl) {
		this.links = links;
		this.sessions = sessions;
		this.paymentService = paymentService;
		this.publicBaseUrl = publicBaseUrl;
	}

	@Transactional
	public CheckoutSessionRow createSession(String merchantId, long amount, String description, String successUrl,
			String cancelUrl) {
		validateRedirectUrl(successUrl, "success_url");
		validateRedirectUrl(cancelUrl, "cancel_url");
		PaymentRow payment = paymentService.create(merchantId, amount, description, null, null, "checkout");
		String id = IdGenerator.next("cs_test");
		sessions.insert(id, merchantId, payment.id(), null, successUrl, cancelUrl, Instant.now().plus(SESSION_TTL));
		return sessions.findById(id).orElseThrow();
	}

	public String sessionUrl(String sessionId) {
		return publicBaseUrl + "/pay/" + sessionId;
	}

	public String linkUrl(String slug) {
		return publicBaseUrl + "/l/" + slug;
	}

	public CheckoutSessionRow getSessionForMerchant(String merchantId, String id) {
		return sessions.findForMerchant(merchantId, id).orElseThrow(CheckoutService::notFound);
	}

	@Transactional
	public PaymentLinkRow createLink(String merchantId, String title, String description, long amount) {
		if (amount < 100 || amount > 100_000_000) {
			throw ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "amount_out_of_range",
					"Amount must be between ₹1.00 and ₹10,00,000.00", "amount");
		}
		String id = IdGenerator.next("link");
		String slug = SecureToken.generate(9);
		links.insert(id, merchantId, slug, title, description, amount);
		return links.findForMerchant(merchantId, id).orElseThrow();
	}

	public List<PaymentLinkRow> listLinks(String merchantId) {
		return links.listForMerchant(merchantId);
	}

	public PaymentLinkRow getLink(String merchantId, String id) {
		return links.findForMerchant(merchantId, id).orElseThrow(CheckoutService::notFound);
	}

	@Transactional
	public PaymentLinkRow updateLink(String merchantId, String id, String title, String description,
			boolean active) {
		if (!links.update(merchantId, id, title, description, active)) {
			throw notFound();
		}
		return links.findForMerchant(merchantId, id).orElseThrow();
	}

	public PaymentLinkRepository.Stats statsFor(String linkId) {
		return links.statsFor(linkId);
	}

	/** docs/ARCHITECTURE.md section 6: https, or http on localhost only. */
	static void validateRedirectUrl(String url, String param) {
		if (url == null) {
			return;
		}
		boolean safe = url.startsWith("https://") || LOCALHOST_URL.matcher(url).matches();
		if (!safe) {
			throw ApiException.of(HttpStatus.UNPROCESSABLE_CONTENT, "invalid_request_error", "unsafe_redirect_url",
					"Must be an https URL, or http on localhost", param);
		}
	}

	static ApiException notFound() {
		return ApiException.of(HttpStatus.NOT_FOUND, "invalid_request_error", "not_found", "Not found");
	}
}
