/**
 * Idempotency-key storage and the replay/conflict decision, exposed to
 * other modules as a named interface of {@code shared} (see
 * docs/ARCHITECTURE.md section 2). Wired to its first endpoint in Phase 04.
 */
@org.springframework.modulith.NamedInterface("idempotency")
package com.surepay.shared.idempotency;
