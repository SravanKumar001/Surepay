# SurePay product requirements

## 1. Product
A Stripe-inspired sandbox payment infrastructure platform. A merchant can sign up, take simulated card and UPI payments through an API, hosted checkout or payment links, manage them, refund them, and see correct books and analytics. Everything works end to end; only the payment networks are simulated.

**Users**
- **Merchant:** uses the dashboard to follow money, refund, configure risk rules and webhooks.
- **Integrating developer:** uses API keys, the REST API and webhooks.
- **Payer:** pays on hosted checkout, without an account.

**Out of scope (v1):** real money or networks, live mode, currencies other than INR, saved cards and customers, subscriptions, authorize-then-capture, 3-D Secure, disputes, payouts and settlement, multi-user merchant accounts (invites, teams), client-side SDKs and publishable keys, outbound email, password reset.

## 2. Functional requirements

### Authentication (FR-AUTH)
1. Register with business name, email and password (12 to 72 bytes). Email is unique, case-insensitive.
2. Log in and log out. Login issues a short-lived access token and a longer-lived refresh token, both server-tracked and revocable; the refresh token rotates on every use.
3. Failed logins are rate limited and don't reveal whether an email exists.
4. One user per merchant account, carrying a role (`owner` for every account in v1). The role exists so an endpoint can require a specific role; it does not imply multiple users share a merchant account, which stays out of scope.
5. View and update the merchant profile: business name and fee rates.
6. Security-relevant actions (register, login, logout, failed login, token refresh, profile change) are recorded in an audit log the merchant can read.

### API keys (FR-KEY)
1. Create named secret keys (`sk_test_…`). The full key is shown once.
2. List keys showing prefix, last four, created and last used.
3. Revoke a key; it stops working immediately.

### Payments (FR-PAY)
1. Create a payment with amount (₹1.00 to ₹10,00,000.00), description, optional customer email and metadata.
2. Confirm with a card or UPI test instrument.
3. Cancel a payment that is not processing or succeeded.
4. A failed attempt leaves the payment open for another attempt.
5. Card results are immediate. UPI is a collect request that stays `processing` and resolves later.
6. Capture is automatic on success.

### Transaction management (FR-TXN)
1. List payments newest first with cursor pagination.
2. Filter by status, method, date range and amount; search by payment ID or customer email.
3. Detail view: amounts, fee, net, timeline of attempts, refunds, risk result, events and ledger entries.
4. Export the filtered list as CSV, safe against spreadsheet formula injection.

### Refunds (FR-REF)
1. Full or partial refunds on succeeded payments; several partial refunds allowed.
2. The total can never exceed the paid amount, including under concurrent requests.
3. Refunds complete immediately. Processing fees are not returned.

### Ledger (FR-LED)
1. Every successful payment and refund posts a balanced double-entry transaction.
2. Merchants see their balance and ledger history.
3. The balance is derived from entries. It may go negative (for example, refunding in full a payment that carried a fee).
4. Fees: card 2.00%, UPI 0.00%, stored per merchant, rounded half-up to the paisa.

### Hosted checkout (FR-CHK)
1. The merchant creates a session by API and sends the payer to its URL.
2. The page shows merchant name, description, amount and a visible sandbox marker; offers card and UPI.
3. Declines show a plain reason and allow retry.
4. On success, redirect to `success_url`; cancel returns to `cancel_url`. Without a URL (payment links), the page shows the result itself.
5. Sessions expire after 30 minutes. A UPI attempt already in progress is still resolved.
6. Merchants must confirm outcomes by API or webhook, not by the redirect.

### Payment links (FR-LINK)
1. Create a reusable link with title, description and fixed amount.
2. Each visit that starts payment creates its own checkout session.
3. Deactivate and reactivate links; an inactive link takes no new payments.
4. Show successful payment count and total per link, computed from payments.

### Fraud detection (FR-RISK)
1. Deterministic, explainable rules evaluated on every attempt. No opaque score.
2. Outcomes: `allow`, `flag` (proceeds, queued for review), `block` (attempt fails).
3. Rules, configurable per merchant (enabled, action, thresholds):

| Rule | Default |
|---|---|
| Amount above threshold | over ₹1,00,000 → flag |
| Attempts on one instrument | more than 10 in 10 minutes → flag |
| Declines on one instrument | 5 or more in 10 minutes → block further attempts |
| Blocklist (customer email or instrument) | block |

4. Each assessment records which rules matched. Reviewers mark flagged payments safe or fraudulent; marking does not move money (refunding is a separate action).

### Webhooks (FR-WH)
1. Register HTTPS endpoints and choose event types. Plain HTTP and local addresses only in local development.
2. Events: `payment.succeeded`, `payment.failed`, `payment.canceled`, `refund.succeeded`, `risk.flagged`.
3. Requests are signed (HMAC-SHA256 with timestamp). The secret is shown once and can be rotated.
4. At-least-once delivery with retries; each attempt is logged and visible.
5. Manual resend.

### Analytics (FR-ANL)
Date-ranged, in Asia/Kolkata days, computed from stored records.

| Metric | Definition |
|---|---|
| Gross volume | Sum of payments that succeeded in the range |
| Refunds | Sum of refunds created in the range |
| Fees | Sum of fee ledger entries in the range |
| Net volume | Gross − refunds − fees |
| Successful payments | Count of payments that succeeded in the range |
| Success rate | Succeeded attempts ÷ (succeeded + failed) attempts completed in the range |
| Average payment | Gross ÷ successful payments |

Also: daily gross and refunds series, and split by method. A ratio with no denominator shows "—", never 0%.

## 3. Test instruments
Any other card number or UPI ID is rejected with `invalid_test_instrument`, so real details cannot be stored. Cards accept any future expiry and any 3-digit CVC.

| Card number | Result |
|---|---|
| 4242 4242 4242 4242 | Success (Visa) |
| 5555 5555 5555 4444 | Success (Mastercard) |
| 4000 0000 0000 0002 | `card_declined` |
| 4000 0000 0000 9995 | `insufficient_funds` |
| 4000 0000 0000 0069 | `expired_card` |
| 4000 0000 0000 0127 | `incorrect_cvc` |
| 4100 0000 0000 0019 | `blocked_by_risk` (always) |

| UPI ID | Result |
|---|---|
| success@surepay | Succeeds after about 3 s |
| failure@surepay | `upi_declined` after about 3 s |
| delayed@surepay | Succeeds after about 30 s |
| timeout@surepay | `upi_timeout` after 5 minutes |

## 4. Non-functional requirements
- **NFR-1 Consistency:** no partial money state after any failure.
- **NFR-2 Idempotency:** safe retries on all money operations.
- **NFR-3 Isolation:** no cross-merchant read or write.
- **NFR-4 Security:** OWASP Top 10 addressed; hashed credentials; SSRF-safe webhooks; no sensitive data in logs.
- **NFR-5 Performance:** on a local machine with 10,000 payments, list and analytics requests under 500 ms at p95.
- **NFR-6 Accessibility:** WCAG 2.2 AA.
- **NFR-7 Responsive:** dashboard and checkout usable from 360 px wide.
- **NFR-8 Operability:** the full stack starts with one Compose command; health checks; structured logs with request IDs.
- **NFR-9 Cost:** no paid services.
