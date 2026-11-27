package com.surepay.webhooks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.net.UnknownHostException;
import org.junit.jupiter.api.Test;

/** docs/ROADMAP.md 08.5: loopback, private, link-local, multicast and metadata addresses are refused. */
class SsrfGuardTest {

	@Test
	void loopbackPrivateLinkLocalAndMulticastAreDisallowed() throws Exception {
		assertThat(SsrfGuard.isDisallowed(InetAddress.getByName("127.0.0.1"))).isTrue();
		assertThat(SsrfGuard.isDisallowed(InetAddress.getByName("::1"))).isTrue();
		assertThat(SsrfGuard.isDisallowed(InetAddress.getByName("10.0.0.5"))).isTrue();
		assertThat(SsrfGuard.isDisallowed(InetAddress.getByName("192.168.1.1"))).isTrue();
		assertThat(SsrfGuard.isDisallowed(InetAddress.getByName("172.16.0.1"))).isTrue();
		// The common cloud metadata address is link-local.
		assertThat(SsrfGuard.isDisallowed(InetAddress.getByName("169.254.169.254"))).isTrue();
		assertThat(SsrfGuard.isDisallowed(InetAddress.getByName("224.0.0.1"))).isTrue();
	}

	@Test
	void ordinaryPublicAddressesAreAllowed() throws Exception {
		assertThat(SsrfGuard.isDisallowed(InetAddress.getByName("8.8.8.8"))).isFalse();
		assertThat(SsrfGuard.isDisallowed(InetAddress.getByName("93.184.216.34"))).isFalse();
	}

	@Test
	void checkHostRefusesALoopbackHostUnlessLocalIsAllowed() {
		assertThatThrownBy(() -> SsrfGuard.checkHost("127.0.0.1", false)).isInstanceOf(UnknownHostException.class);
	}

	@Test
	void checkHostPermitsALoopbackHostWhenLocalIsAllowed() throws Exception {
		SsrfGuard.checkHost("127.0.0.1", true); // must not throw
	}
}
