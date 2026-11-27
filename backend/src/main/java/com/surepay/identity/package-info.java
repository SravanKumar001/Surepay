/**
 * Merchants, users, sessions and API keys. See docs/ARCHITECTURE.md section 2.
 * Implemented starting Phase 02.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"shared", "shared::context", "shared::web", "shared::id"})
package com.surepay.identity;
