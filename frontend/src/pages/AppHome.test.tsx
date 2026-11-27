import { afterEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { AuthProvider } from '../auth/AuthContext'
import { AppHome } from './AppHome'

function jsonResponse(status: number, body: unknown) {
  return { ok: status < 300, status, text: () => Promise.resolve(JSON.stringify(body)) }
}

const ME = { user_id: 'usr_1', merchant_id: 'mer_1', email: 'owner@example.com', role: 'owner' }

const SUMMARY = {
  from: '2026-10-29',
  to: '2026-11-27',
  gross_volume: 450_00,
  refund_volume: 30_00,
  fees: 6_00,
  net_volume: 414_00,
  payment_count: 3,
  success_rate: 0.75,
  average_payment: 150_00,
  by_method: [
    { method: 'card', count: 2, gross_volume: 300_00 },
    { method: 'upi', count: 1, gross_volume: 150_00 },
  ],
}

const EMPTY_SUMMARY = {
  from: '2026-10-29',
  to: '2026-11-27',
  gross_volume: 0,
  refund_volume: 0,
  fees: 0,
  net_volume: 0,
  payment_count: 0,
  success_rate: null,
  average_payment: null,
  by_method: [],
}

const SERIES = { data: [{ date: '2026-11-27', gross_volume: 450_00, payment_count: 3, refund_volume: 30_00 }] }
const EMPTY_SERIES = { data: [{ date: '2026-11-27', gross_volume: 0, payment_count: 0, refund_volume: 0 }] }

const PAYMENT = {
  id: 'pay_1',
  amount: 150_00,
  currency: 'INR',
  status: 'succeeded',
  description: null,
  customer_email: null,
  metadata: null,
  amount_refunded: 0,
  fee_amount: 200,
  net_amount: 14_800,
  created_at: '2026-11-27T09:30:00Z',
  updated_at: '2026-11-27T09:30:00Z',
}

afterEach(() => {
  vi.unstubAllGlobals()
})

function renderAppHome() {
  return render(
    <MemoryRouter initialEntries={['/app']}>
      <AuthProvider>
        <AppHome />
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('AppHome', () => {
  it('shows the figures, chart table and recent payments once loaded', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) => {
        if (url === '/api/v1/auth/me') return Promise.resolve(jsonResponse(200, ME))
        if (url.startsWith('/api/v1/analytics/summary')) return Promise.resolve(jsonResponse(200, SUMMARY))
        if (url.startsWith('/api/v1/analytics/timeseries')) return Promise.resolve(jsonResponse(200, SERIES))
        if (url === '/api/v1/payments') return Promise.resolve(jsonResponse(200, { data: [PAYMENT], has_more: false }))
        throw new Error(`unexpected fetch ${url}`)
      }),
    )

    renderAppHome()

    await screen.findByText('Transactions by method')
    expect(screen.getAllByText('₹450.00').length).toBeGreaterThan(0) // gross volume (figure + chart table)
    expect(screen.getAllByText('₹30.00').length).toBeGreaterThan(0) // refunds (figure + chart table)
    expect(screen.getByText('75.0%')).toBeTruthy() // success rate
    expect(screen.getByText('Transactions by method')).toBeTruthy()
    expect(screen.getByText('View as table')).toBeTruthy()
    expect(screen.getByText('pay_1')).toBeTruthy()
  })

  it('shows an error with a retry action when loading fails', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) => {
        if (url === '/api/v1/auth/me') return Promise.resolve(jsonResponse(200, ME))
        return Promise.resolve({ ok: false, status: 500, text: () => Promise.resolve('') })
      }),
    )

    renderAppHome()

    expect(await screen.findByText('Could not load the overview.')).toBeTruthy()
    expect(screen.getByRole('button', { name: 'Retry' })).toBeTruthy()
  })

  it('says when there is no activity in the selected range', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) => {
        if (url === '/api/v1/auth/me') return Promise.resolve(jsonResponse(200, ME))
        if (url.startsWith('/api/v1/analytics/summary')) return Promise.resolve(jsonResponse(200, EMPTY_SUMMARY))
        if (url.startsWith('/api/v1/analytics/timeseries')) return Promise.resolve(jsonResponse(200, EMPTY_SERIES))
        if (url === '/api/v1/payments') return Promise.resolve(jsonResponse(200, { data: [], has_more: false }))
        throw new Error(`unexpected fetch ${url}`)
      }),
    )

    renderAppHome()

    await waitFor(() => expect(screen.getByText(/No activity between/)).toBeTruthy())
    expect(screen.getAllByText('—').length).toBeGreaterThan(0) // success rate / average payment with no denominator
  })
})
