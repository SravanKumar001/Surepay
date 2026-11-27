import { api } from './client'

export interface MethodBreakdown {
  method: 'card' | 'upi'
  count: number
  gross_volume: number
}

export interface AnalyticsSummary {
  from: string
  to: string
  gross_volume: number
  refund_volume: number
  fees: number
  net_volume: number
  payment_count: number
  success_rate: number | null
  average_payment: number | null
  by_method: MethodBreakdown[]
}

export interface TimeseriesPoint {
  date: string
  gross_volume: number
  payment_count: number
  refund_volume: number
}

export interface Timeseries {
  data: TimeseriesPoint[]
}

export function getAnalyticsSummary(from: string, to: string): Promise<AnalyticsSummary> {
  return api<AnalyticsSummary>('GET', `/v1/analytics/summary?from=${from}&to=${to}`)
}

export function getAnalyticsTimeseries(from: string, to: string): Promise<Timeseries> {
  return api<Timeseries>('GET', `/v1/analytics/timeseries?from=${from}&to=${to}`)
}
