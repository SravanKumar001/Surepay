package com.surepay.shared.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.security.SecureRandom;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.GenericFilterBean;

/**
 * Assigns a request ID to every request, exposes it on the response and in
 * the logging context (MDC key "requestId"), and clears the context
 * afterward so IDs never leak between requests on a reused thread.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends GenericFilterBean {

	public static final String HEADER = "X-Request-Id";
	public static final String MDC_KEY = "requestId";

	private static final SecureRandom RANDOM = new SecureRandom();
	private static final char[] ALPHABET =
			"0123456789abcdefghijklmnopqrstuvwxyz".toCharArray();

	@Override
	public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
			throws IOException, ServletException {
		String requestId = newRequestId();
		MDC.put(MDC_KEY, requestId);
		((HttpServletResponse) response).setHeader(HEADER, requestId);
		try {
			chain.doFilter(request, response);
		} finally {
			MDC.remove(MDC_KEY);
		}
	}

	private static String newRequestId() {
		StringBuilder sb = new StringBuilder("req_");
		for (int i = 0; i < 20; i++) {
			sb.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
		}
		return sb.toString();
	}
}
