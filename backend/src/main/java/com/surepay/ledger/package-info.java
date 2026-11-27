/**
 * Double-entry ledger: accounts, transactions, entries and balance. See
 * docs/ARCHITECTURE.md section 2. Implemented starting Phase 03.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"shared", "shared::context", "shared::web", "shared::id"})
package com.surepay.ledger;
