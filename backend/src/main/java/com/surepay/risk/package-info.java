/**
 * Fraud rules, blocklist and assessments. See docs/ARCHITECTURE.md section 2.
 * Implemented starting Phase 07. Exposes an {@code AttemptHistory} interface
 * that {@code payments} implements, so the attempt-history dependency stays
 * one-way (payments -> risk, never risk -> payments).
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"shared"})
package com.surepay.risk;
