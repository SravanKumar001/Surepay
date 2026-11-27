import { afterEach, describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { LedgerPage } from './LedgerPage'

function jsonResponse(status: number, body: unknown) {
  return { ok: status < 300, status, text: () => Promise.resolve(JSON.stringify(body)) }
}

const TRANSACTION = {
  id: 'ltx_1',
  source_type: 'payment',
  source_id: 'pay_1',
  payment_id: 'pay_1',
  description: 'Order 1042',
  created_at: '2026-11-27T09:30:00Z',
  entries: [
    { account: 'processor_clearing', direction: 'debit', amount: 149900 },
    { account: 'merchant_payable', direction: 'credit', amount: 146902 },
    { account: 'platform_fee_revenue', direction: 'credit', amount: 2998 },
  ],
}

afterEach(() => {
  vi.unstubAllGlobals()
})

function renderLedger() {
  return render(
    <MemoryRouter initialEntries={['/app/ledger']}>
      <LedgerPage />
    </MemoryRouter>,
  )
}

describe('LedgerPage', () => {
  it('shows the balance and ledger entries', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) => {
        if (url === '/api/v1/balance') return Promise.resolve(jsonResponse(200, { currency: 'INR', amount: 500000 }))
        if (url === '/api/v1/ledger/transactions')
          return Promise.resolve(jsonResponse(200, { data: [TRANSACTION], has_more: false }))
        throw new Error(`unexpected fetch ${url}`)
      }),
    )

    renderLedger()

    expect(await screen.findByText('₹5,000.00')).toBeTruthy()
    expect(screen.getByText('₹1,469.02')).toBeTruthy()
    expect(screen.getByText('ltx_1')).toBeTruthy()
    expect(screen.getByText('processor_clearing')).toBeTruthy()
  })

  it('shows an empty state when there are no transactions', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) => {
        if (url === '/api/v1/balance') return Promise.resolve(jsonResponse(200, { currency: 'INR', amount: 0 }))
        if (url === '/api/v1/ledger/transactions')
          return Promise.resolve(jsonResponse(200, { data: [], has_more: false }))
        throw new Error(`unexpected fetch ${url}`)
      }),
    )

    renderLedger()

    expect(await screen.findByText('No ledger transactions yet. They appear once a payment succeeds.')).toBeTruthy()
  })
})
