package com.surepay;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Integration test against real PostgreSQL and Redis (Testcontainers), per
 * AGENTS.md testing rules: proves the application actually connects to both,
 * not that the beans merely exist. {@link HealthEndpoint} aggregates both the
 * datasource and Redis health indicators.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class HealthEndpointIT {

	@Autowired
	private HealthEndpoint healthEndpoint;

	@Test
	void healthReportsUpWithRealDependencies() {
		assertThat(healthEndpoint.health().getStatus()).isEqualTo(Status.UP);
	}
}
