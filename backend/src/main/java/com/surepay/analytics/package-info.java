/**
 * Read-only reporting. See docs/ARCHITECTURE.md section 2. Implemented
 * starting Phase 09. Reads other modules' tables directly with read-only SQL
 * rather than depending on their Java types.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"shared", "shared::context", "shared::web", "shared::id"})
package com.surepay.analytics;
