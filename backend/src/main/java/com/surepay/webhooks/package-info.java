/**
 * Events, webhook endpoints and deliveries. See docs/ARCHITECTURE.md section 2.
 * Implemented starting Phase 08. Listens for events published by payments and
 * refunds; those modules never depend on webhooks.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"shared", "shared::context", "shared::web", "shared::id", "identity", "payments", "refunds"})
package com.surepay.webhooks;
