import { api } from './client'

export interface CardSummary {
  brand: string
  last4: string
}

export interface UpiSummary {
  vpa: string
}

export interface PaymentAttempt {
  id: string
  method: 'card' | 'upi'
  status: 'processing' | 'succeeded' | 'failed'
  failure_code: string | null
  card?: CardSummary
  upi?: UpiSummary
  created_at: string
  completed_at: string | null
}

export interface Payment {
  id: string
  amount: number
  currency: string
  status: 'requires_payment_method' | 'processing' | 'succeeded' | 'canceled'
  description: string | null
  customer_email: string | null
  metadata: Record<string, unknown> | null
  amount_refunded: number
  fee_amount: number
  net_amount: number
  latest_attempt?: PaymentAttempt
  attempts?: PaymentAttempt[]
  created_at: string
  updated_at: string
}

export interface PaymentList {
  data: Payment[]
  has_more: boolean
}

export interface PaymentFilters {
  status?: string
  method?: string
  amountGte?: number
  amountLte?: number
  q?: string
}

function idempotencyKey(): string {
  return crypto.randomUUID()
}

export function createPayment(
  amount: number,
  description?: string,
  customerEmail?: string,
): Promise<Payment> {
  return api<Payment>(
    'POST',
    '/v1/payments',
    { amount, description, customer_email: customerEmail },
    { 'Idempotency-Key': idempotencyKey() },
  )
}

export function confirmWithCard(
  paymentId: string,
  number: string,
  expMonth: number,
  expYear: number,
  cvc: string,
): Promise<Payment> {
  return api<Payment>(
    'POST',
    `/v1/payments/${paymentId}/confirm`,
    { method: 'card', card: { number, exp_month: expMonth, exp_year: expYear, cvc } },
    { 'Idempotency-Key': idempotencyKey() },
  )
}

export function confirmWithUpi(paymentId: string, vpa: string): Promise<Payment> {
  return api<Payment>(
    'POST',
    `/v1/payments/${paymentId}/confirm`,
    { method: 'upi', upi: { vpa } },
    { 'Idempotency-Key': idempotencyKey() },
  )
}

export function cancelPayment(paymentId: string): Promise<Payment> {
  return api<Payment>('POST', `/v1/payments/${paymentId}/cancel`, undefined, {
    'Idempotency-Key': idempotencyKey(),
  })
}

export function getPayment(paymentId: string): Promise<Payment> {
  return api<Payment>('GET', `/v1/payments/${paymentId}`)
}

function filtersToQuery(filters: PaymentFilters, extra: Record<string, string> = {}): string {
  const params = new URLSearchParams(extra)
  if (filters.status) params.set('status', filters.status)
  if (filters.method) params.set('method', filters.method)
  if (filters.amountGte != null) params.set('amount_gte', String(filters.amountGte))
  if (filters.amountLte != null) params.set('amount_lte', String(filters.amountLte))
  if (filters.q) params.set('q', filters.q)
  const query = params.toString()
  return query ? `?${query}` : ''
}

export function listPayments(filters: PaymentFilters = {}, startingAfter?: string): Promise<PaymentList> {
  const extra: Record<string, string> = {}
  if (startingAfter) extra.starting_after = startingAfter
  return api<PaymentList>('GET', `/v1/payments${filtersToQuery(filters, extra)}`)
}

export function exportPaymentsUrl(filters: PaymentFilters = {}): string {
  return `/api/v1/payments/export${filtersToQuery(filters)}`
}
