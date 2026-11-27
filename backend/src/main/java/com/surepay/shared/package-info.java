/**
 * Shared kernel: money, identifiers, errors, merchant context, idempotency and
 * rate limiting. Depends on nothing else in the application. See
 * docs/ARCHITECTURE.md section 2.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {})
package com.surepay.shared;
