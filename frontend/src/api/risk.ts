import { api } from './client'

export type RuleType = 'amount_threshold' | 'attempt_velocity' | 'decline_velocity' | 'blocklist'
export type RuleAction = 'flag' | 'block'

export interface RiskRule {
  type: RuleType
  enabled: boolean
  action: RuleAction
  threshold_amount: number | null
  threshold_count: number | null
  window_seconds: number | null
  updated_at: string
}

export interface BlocklistEntry {
  id: string
  kind: 'email' | 'instrument'
  value: string
  created_at: string
}

export interface RiskAssessment {
  id: string
  attempt_id: string
  payment_id: string
  instrument_fingerprint: string
  outcome: 'allow' | 'flag' | 'block'
  matched_rules: string[]
  review_status: 'open' | 'safe' | 'fraud' | null
  reviewed_at: string | null
  reviewed_by: string | null
  created_at: string
}

export interface RiskAssessmentList {
  data: RiskAssessment[]
  has_more: boolean
}

export function listRiskRules(): Promise<RiskRule[]> {
  return api<RiskRule[]>('GET', '/v1/risk/rules')
}

export function updateRiskRule(
  type: RuleType,
  enabled: boolean,
  action: RuleAction,
  thresholdAmount: number | null,
  thresholdCount: number | null,
  windowSeconds: number | null,
): Promise<RiskRule> {
  return api<RiskRule>('PUT', `/v1/risk/rules/${type}`, {
    enabled,
    action,
    threshold_amount: thresholdAmount,
    threshold_count: thresholdCount,
    window_seconds: windowSeconds,
  })
}

export function listBlocklist(): Promise<BlocklistEntry[]> {
  return api<BlocklistEntry[]>('GET', '/v1/risk/blocklist')
}

export function addBlocklistEmail(email: string): Promise<BlocklistEntry> {
  return api<BlocklistEntry>('POST', '/v1/risk/blocklist', { kind: 'email', value: email })
}

export function addBlocklistInstrument(attemptId: string): Promise<BlocklistEntry> {
  return api<BlocklistEntry>('POST', '/v1/risk/blocklist', { kind: 'instrument', attempt_id: attemptId })
}

export function deleteBlocklistEntry(id: string): Promise<void> {
  return api<void>('DELETE', `/v1/risk/blocklist/${id}`)
}

export function listRiskAssessments(
  filters: { outcome?: string; reviewStatus?: string; paymentId?: string } = {},
  startingAfter?: string,
): Promise<RiskAssessmentList> {
  const params = new URLSearchParams()
  if (filters.outcome) params.set('outcome', filters.outcome)
  if (filters.reviewStatus) params.set('review_status', filters.reviewStatus)
  if (filters.paymentId) params.set('payment_id', filters.paymentId)
  if (startingAfter) params.set('starting_after', startingAfter)
  const query = params.toString()
  return api<RiskAssessmentList>('GET', `/v1/risk/assessments${query ? `?${query}` : ''}`)
}

export function reviewAssessment(id: string, status: 'safe' | 'fraud'): Promise<RiskAssessment> {
  return api<RiskAssessment>('POST', `/v1/risk/assessments/${id}/review`, { status })
}
