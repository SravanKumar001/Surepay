import { api } from './client'

export interface ApiKey {
  id: string
  name: string
  prefix: string
  last4: string
  secret?: string
  last_used_at: string | null
  created_at: string
}

export interface ApiKeyList {
  data: ApiKey[]
  has_more: boolean
}

export function listApiKeys(): Promise<ApiKeyList> {
  return api<ApiKeyList>('GET', '/v1/api_keys')
}

export function createApiKey(name: string): Promise<ApiKey> {
  return api<ApiKey>('POST', '/v1/api_keys', { name })
}

export function revokeApiKey(id: string): Promise<void> {
  return api<void>('DELETE', `/v1/api_keys/${id}`)
}
