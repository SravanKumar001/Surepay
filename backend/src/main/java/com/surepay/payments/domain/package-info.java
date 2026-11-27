/**
 * Row types returned by {@code PaymentService}'s public methods, exposed to
 * other modules as a named interface of {@code payments} (see
 * docs/ARCHITECTURE.md section 2) — {@code checkout} reads payment/attempt
 * state for its payer-facing views.
 */
@org.springframework.modulith.NamedInterface("domain")
package com.surepay.payments.domain;
