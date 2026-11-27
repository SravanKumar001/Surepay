import { api } from './client'

export interface PublicAttempt {
  method: 'card' | 'upi'
  status: 'processing' | 'succeeded' | 'failed'
  failure_code: string | null
  card_brand?: string
  card_last4?: string
  upi_vpa?: string
}

export interface PublicSession {
  id: string
  merchant_name: string
  amount: number
  currency: string
  description: string | null
  status: 'open' | 'completed' | 'expired'
  success_url: string | null
  cancel_url: string | null
  expires_at: string
  latest_attempt?: PublicAttempt
}

export interface PublicLink {
  title: string
  description: string | null
  amount: number
  currency: string
  merchant_name: string
}

function idempotencyKey(): string {
  return crypto.randomUUID()
}

export function getCheckoutSession(id: string): Promise<PublicSession> {
  return api<PublicSession>('GET', `/checkout/v1/sessions/${id}`)
}

export function confirmWithCard(
  id: string,
  number: string,
  expMonth: number,
  expYear: number,
  cvc: string,
): Promise<PublicSession> {
  return api<PublicSession>(
    'POST',
    `/checkout/v1/sessions/${id}/confirm`,
    { method: 'card', card: { number, exp_month: expMonth, exp_year: expYear, cvc } },
    { 'Idempotency-Key': idempotencyKey() },
  )
}

export function confirmWithUpi(id: string, vpa: string): Promise<PublicSession> {
  return api<PublicSession>(
    'POST',
    `/checkout/v1/sessions/${id}/confirm`,
    { method: 'upi', upi: { vpa } },
    { 'Idempotency-Key': idempotencyKey() },
  )
}

export function getPaymentLink(slug: string): Promise<PublicLink> {
  return api<PublicLink>('GET', `/checkout/v1/links/${slug}`)
}

export function createSessionFromLink(slug: string): Promise<PublicSession> {
  return api<PublicSession>('POST', `/checkout/v1/links/${slug}/sessions`)
}
