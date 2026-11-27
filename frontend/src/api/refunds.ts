import { api } from './client'

export interface Refund {
  id: string
  payment_id: string
  amount: number
  reason: string | null
  status: 'succeeded'
  created_at: string
}

export interface RefundList {
  data: Refund[]
  has_more: boolean
}

function idempotencyKey(): string {
  return crypto.randomUUID()
}

export function createRefund(paymentId: string, amount?: number, reason?: string): Promise<Refund> {
  return api<Refund>(
    'POST',
    '/v1/refunds',
    { payment_id: paymentId, amount, reason },
    { 'Idempotency-Key': idempotencyKey() },
  )
}

export function getRefund(id: string): Promise<Refund> {
  return api<Refund>('GET', `/v1/refunds/${id}`)
}

export function listRefunds(paymentId?: string, startingAfter?: string): Promise<RefundList> {
  const params = new URLSearchParams()
  if (paymentId) params.set('payment_id', paymentId)
  if (startingAfter) params.set('starting_after', startingAfter)
  const query = params.toString()
  return api<RefundList>('GET', `/v1/refunds${query ? `?${query}` : ''}`)
}
