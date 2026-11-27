/**
 * Checkout sessions, payment links and the public payer API. See
 * docs/ARCHITECTURE.md section 2. Implemented starting Phase 05.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"shared", "identity", "payments"})
package com.surepay.checkout;
