package com.surepay.modularity;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.surepay.SurepayBackendApplication;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/**
 * Verifies the module boundaries fixed in docs/ARCHITECTURE.md section 2:
 * each top-level package under com.surepay is an application module, and a
 * module may depend only on the modules its own code imports. A dependency
 * not listed in that table should make {@code verify()} fail; see
 * docs/PROGRESS.md Phase 01 for the violation that was deliberately
 * introduced and reverted to confirm this.
 */
class ModularityTests {

	private static final ApplicationModules MODULES = ApplicationModules.of(SurepayBackendApplication.class);

	@Test
	void moduleStructureIsRespected() {
		MODULES.verify();
	}

	@Test
	void everyPlannedModuleIsDetected() {
		var names = MODULES.stream().map(m -> m.getIdentifier().toString()).toList();
		for (String expected : new String[] {"shared", "identity", "ledger", "risk", "payments", "refunds",
				"checkout", "webhooks", "analytics"}) {
			assertTrue(names.contains(expected), "missing module: " + expected);
		}
	}
}
