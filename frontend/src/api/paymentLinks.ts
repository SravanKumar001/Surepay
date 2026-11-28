import { api } from './client'

export interface PaymentLink {
  id: string
  slug: string
  url: string
  title: string
  description: string | null
  amount: number
  currency: string
  active: boolean
  successful_count: number
  successful_total: number
  created_at: string
  updated_at: string
}

export interface PaymentLinkList {
  data: PaymentLink[]
  has_more: boolean
}

function idempotencyKey(): string {
  return crypto.randomUUID()
}

export function listPaymentLinks(): Promise<PaymentLinkList> {
  return api<PaymentLinkList>('GET', '/v1/payment_links')
}

export function createPaymentLink(title: string, description: string | undefined, amount: number): Promise<PaymentLink> {
  return api<PaymentLink>(
    'POST',
    '/v1/payment_links',
    { title, description, amount },
    { 'Idempotency-Key': idempotencyKey() },
  )
}

export function updatePaymentLink(
  id: string,
  title: string,
  description: string | undefined,
  active: boolean,
): Promise<PaymentLink> {
  return api<PaymentLink>('PATCH', `/v1/payment_links/${id}`, { title, description, active })
}
