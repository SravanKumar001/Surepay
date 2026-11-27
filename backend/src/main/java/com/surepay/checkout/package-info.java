/**
 * Checkout sessions, payment links and the public payer API. See
 * docs/ARCHITECTURE.md section 2. Implemented starting Phase 05.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"shared", "shared::context", "shared::web",
		"shared::id", "shared::idempotency", "identity", "identity::repo", "payments", "payments::domain"})
package com.surepay.checkout;
