/**
 * Payments, attempts, the sandbox simulator, the state machine and the UPI
 * resolver. See docs/ARCHITECTURE.md section 2. Implemented starting Phase 04.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"shared", "identity", "ledger", "risk"})
package com.surepay.payments;
