import { afterEach, describe, expect, it, vi } from 'vitest'
import { render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { PaymentsListPage } from './PaymentsListPage'

function jsonResponse(status: number, body: unknown) {
  return { ok: status < 300, status, text: () => Promise.resolve(JSON.stringify(body)) }
}

const PAYMENT = {
  id: 'pay_1',
  amount: 149900,
  currency: 'INR',
  status: 'succeeded',
  description: 'Order 1042',
  customer_email: 'a@example.com',
  metadata: null,
  amount_refunded: 0,
  fee_amount: 2998,
  net_amount: 146902,
  latest_attempt: { id: 'att_1', method: 'card', status: 'succeeded', failure_code: null, created_at: '2026-11-27T09:30:00Z', completed_at: '2026-11-27T09:30:00Z' },
  created_at: '2026-11-27T09:30:00Z',
  updated_at: '2026-11-27T09:30:00Z',
}

afterEach(() => {
  vi.unstubAllGlobals()
})

function renderList() {
  return render(
    <MemoryRouter initialEntries={['/app/payments']}>
      <PaymentsListPage />
    </MemoryRouter>,
  )
}

describe('PaymentsListPage', () => {
  it('lists payments with status and formatted amount', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) => {
        if (url === '/api/v1/payments') return Promise.resolve(jsonResponse(200, { data: [PAYMENT], has_more: false }))
        throw new Error(`unexpected fetch ${url}`)
      }),
    )

    renderList()

    expect(await screen.findByText('pay_1')).toBeTruthy()
    const table = screen.getByRole('table')
    expect(within(table).getByText('₹1,499.00')).toBeTruthy()
    expect(within(table).getByText('Succeeded')).toBeTruthy()
  })

  it('shows an empty state when there are no payments', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(() => Promise.resolve(jsonResponse(200, { data: [], has_more: false }))),
    )

    renderList()

    expect(await screen.findByText('No payments yet. Create one to get started.')).toBeTruthy()
  })
})
