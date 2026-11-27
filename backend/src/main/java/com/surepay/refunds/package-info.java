/**
 * Full and partial refunds on succeeded payments. See docs/ARCHITECTURE.md
 * section 2. Implemented starting Phase 06.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"shared", "shared::context", "shared::web",
		"shared::id", "shared::idempotency", "payments", "payments::domain", "ledger"})
package com.surepay.refunds;
