package com.surepay.webhooks;

import java.net.InetAddress;
import java.net.UnknownHostException;

/**
 * Refuses loopback, private, link-local, multicast and metadata addresses
 * at connect time (docs/ARCHITECTURE.md section 6 "Webhook delivery"), the
 * same check whether it is run against a URL's host at endpoint creation
 * or against a resolved address right before the HTTP connection opens.
 * The link-local check alone already covers the common cloud metadata
 * address (169.254.169.254).
 */
final class SsrfGuard {

	private SsrfGuard() {
	}

	static boolean isDisallowed(InetAddress address) {
		return address.isLoopbackAddress() || address.isLinkLocalAddress() || address.isSiteLocalAddress()
				|| address.isMulticastAddress() || address.isAnyLocalAddress();
	}

	/** Resolves {@code host} and throws if any resolved address is refused and {@code allowLocal} is false. */
	static void checkHost(String host, boolean allowLocal) throws UnknownHostException {
		if (allowLocal) {
			return;
		}
		for (InetAddress address : InetAddress.getAllByName(host)) {
			if (isDisallowed(address)) {
				throw new UnknownHostException(
						host + " resolves to " + address.getHostAddress() + ", which is refused");
			}
		}
	}
}
