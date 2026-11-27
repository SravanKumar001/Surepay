/**
 * Narrow read access to identity's own tables for other modules, exposed as
 * a named interface of {@code identity} (see docs/ARCHITECTURE.md section
 * 2) — {@code payments} reads a merchant's fee rates through
 * {@link com.surepay.identity.repo.MerchantRepository#findFeeRates}.
 */
@org.springframework.modulith.NamedInterface("repo")
package com.surepay.identity.repo;
