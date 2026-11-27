package com.surepay.webhooks;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.SystemDefaultDnsResolver;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The one HTTP client webhook delivery uses: no redirects, a 10 s timeout,
 * and a {@link DnsResolver} that refuses to resolve a disallowed address
 * unless local delivery is explicitly on (docs/ARCHITECTURE.md section 6
 * "Webhook delivery"; docs/ROADMAP.md 08.5). Checking the *resolved*
 * address, not just the URL's hostname, is what a DNS-rebinding attempt
 * can't get around.
 */
@Configuration
public class WebhookHttpClientConfig {

	/** Overridable in tests so the retry schedule can be verified without real waiting (docs/ROADMAP.md 08.3). */
	@Bean
	public Clock clock() {
		return Clock.systemUTC();
	}

	@Bean
	public CloseableHttpClient webhookHttpClient(@Value("${surepay.webhooks.allow-local}") boolean allowLocal) {
		DnsResolver guarded = new GuardedDnsResolver(allowLocal);
		var connectionManager = PoolingHttpClientConnectionManagerBuilder.create()
				.setDnsResolver(guarded)
				.setDefaultConnectionConfig(ConnectionConfig.custom()
						.setConnectTimeout(Timeout.ofSeconds(10))
						.build())
				.build();
		RequestConfig requestConfig = RequestConfig.custom()
				.setResponseTimeout(Timeout.ofSeconds(10))
				.build();
		return HttpClients.custom()
				.setConnectionManager(connectionManager)
				.disableRedirectHandling()
				.setDefaultRequestConfig(requestConfig)
				.build();
	}

	private record GuardedDnsResolver(boolean allowLocal) implements DnsResolver {

		@Override
		public InetAddress[] resolve(String host) throws UnknownHostException {
			InetAddress[] addresses = SystemDefaultDnsResolver.INSTANCE.resolve(host);
			if (!allowLocal) {
				for (InetAddress address : addresses) {
					if (SsrfGuard.isDisallowed(address)) {
						throw new UnknownHostException(
								host + " resolves to " + address.getHostAddress() + ", which is refused");
					}
				}
			}
			return addresses;
		}

		@Override
		public String resolveCanonicalHostname(String host) throws UnknownHostException {
			return SystemDefaultDnsResolver.INSTANCE.resolveCanonicalHostname(host);
		}
	}
}
