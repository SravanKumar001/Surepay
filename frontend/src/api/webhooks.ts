import { api } from './client'

export const WEBHOOK_EVENT_TYPES = [
  'payment.succeeded',
  'payment.failed',
  'payment.canceled',
  'refund.succeeded',
  'risk.flagged',
] as const

export interface WebhookEndpoint {
  id: string
  url: string
  enabled_events: string[]
  secret?: string
  enabled: boolean
  created_at: string
  updated_at: string
}

export interface WebhookEndpointList {
  data: WebhookEndpoint[]
  has_more: boolean
}

export function listWebhookEndpoints(): Promise<WebhookEndpointList> {
  return api<WebhookEndpointList>('GET', '/v1/webhook_endpoints')
}

export function createWebhookEndpoint(url: string, enabledEvents: string[]): Promise<WebhookEndpoint> {
  return api<WebhookEndpoint>('POST', '/v1/webhook_endpoints', { url, enabled_events: enabledEvents })
}

export function updateWebhookEndpoint(
  id: string,
  url: string,
  enabledEvents: string[],
  enabled: boolean,
): Promise<WebhookEndpoint> {
  return api<WebhookEndpoint>('PATCH', `/v1/webhook_endpoints/${id}`, {
    url,
    enabled_events: enabledEvents,
    enabled,
  })
}

export function deleteWebhookEndpoint(id: string): Promise<void> {
  return api<void>('DELETE', `/v1/webhook_endpoints/${id}`)
}

export function rotateWebhookSecret(id: string): Promise<WebhookEndpoint> {
  return api<WebhookEndpoint>('POST', `/v1/webhook_endpoints/${id}/rotate_secret`)
}

export interface WebhookEvent {
  id: string
  type: string
  object_id: string
  payment_id: string
  data: Record<string, unknown>
  created_at: string
}

export interface WebhookEventList {
  data: WebhookEvent[]
  has_more: boolean
}

export function listEvents(startingAfter?: string): Promise<WebhookEventList> {
  const query = startingAfter ? `?starting_after=${encodeURIComponent(startingAfter)}` : ''
  return api<WebhookEventList>('GET', `/v1/events${query}`)
}

export interface WebhookDeliveryAttempt {
  response_status: number | null
  error: string | null
  duration_ms: number
  created_at: string
}

export interface WebhookDelivery {
  id: string
  event_id: string
  endpoint_id: string
  status: 'pending' | 'succeeded' | 'failed'
  attempt_count: number
  next_attempt_at: string | null
  attempts?: WebhookDeliveryAttempt[]
  created_at: string
  updated_at: string
}

export interface WebhookDeliveryList {
  data: WebhookDelivery[]
  has_more: boolean
}

export function listDeliveries(startingAfter?: string): Promise<WebhookDeliveryList> {
  const query = startingAfter ? `?starting_after=${encodeURIComponent(startingAfter)}` : ''
  return api<WebhookDeliveryList>('GET', `/v1/webhook_deliveries${query}`)
}

export function getDelivery(id: string): Promise<WebhookDelivery> {
  return api<WebhookDelivery>('GET', `/v1/webhook_deliveries/${id}`)
}

export function resendDelivery(id: string): Promise<WebhookDelivery> {
  return api<WebhookDelivery>('POST', `/v1/webhook_deliveries/${id}/resend`)
}
