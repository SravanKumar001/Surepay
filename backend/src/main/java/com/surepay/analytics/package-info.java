/**
 * Read-only reporting. See docs/ARCHITECTURE.md section 2. Implemented
 * starting Phase 09. Reads other modules' tables directly with read-only SQL
 * rather than depending on their Java types.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"shared"})
package com.surepay.analytics;
