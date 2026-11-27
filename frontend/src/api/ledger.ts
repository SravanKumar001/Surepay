import { api } from './client'

export interface Balance {
  currency: string
  amount: number
}

export interface LedgerEntry {
  account: string
  direction: 'debit' | 'credit'
  amount: number
}

export interface LedgerTransaction {
  id: string
  source_type: 'payment' | 'refund'
  source_id: string
  payment_id: string
  description: string | null
  created_at: string
  entries: LedgerEntry[]
}

export interface LedgerTransactionList {
  data: LedgerTransaction[]
  has_more: boolean
}

export function getBalance(): Promise<Balance> {
  return api<Balance>('GET', '/v1/balance')
}

export function listLedgerTransactions(startingAfter?: string): Promise<LedgerTransactionList> {
  const query = startingAfter ? `?starting_after=${encodeURIComponent(startingAfter)}` : ''
  return api<LedgerTransactionList>('GET', `/v1/ledger/transactions${query}`)
}
