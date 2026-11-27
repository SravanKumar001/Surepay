import { afterEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router'
import { PaymentDetailPage } from './PaymentDetailPage'

function jsonResponse(status: number, body: unknown) {
  return { ok: status < 300, status, text: () => Promise.resolve(JSON.stringify(body)) }
}

const OPEN_PAYMENT = {
  id: 'pay_1',
  amount: 500000,
  currency: 'INR',
  status: 'requires_payment_method',
  description: 'Order 9',
  customer_email: null,
  metadata: null,
  amount_refunded: 0,
  fee_amount: 0,
  net_amount: 0,
  attempts: [],
  created_at: '2026-11-27T09:30:00Z',
  updated_at: '2026-11-27T09:30:00Z',
}

afterEach(() => {
  vi.unstubAllGlobals()
})

function renderDetail() {
  return render(
    <MemoryRouter initialEntries={['/app/payments/pay_1']}>
      <Routes>
        <Route path="/app/payments/:id" element={<PaymentDetailPage />} />
      </Routes>
    </MemoryRouter>,
  )
}

describe('PaymentDetailPage', () => {
  it('confirms an open payment with a test card', async () => {
    const CONFIRMED_PAYMENT = {
      ...OPEN_PAYMENT,
      status: 'succeeded',
      fee_amount: 10000,
      net_amount: 490000,
      attempts: [
        {
          id: 'att_1',
          method: 'card',
          status: 'succeeded',
          failure_code: null,
          card: { brand: 'visa', last4: '4242' },
          created_at: '2026-11-27T09:31:00Z',
          completed_at: '2026-11-27T09:31:00Z',
        },
      ],
    }
    let confirmed = false
    const fetchMock = vi.fn((url: string, init?: RequestInit) => {
      if (url === '/api/v1/payments/pay_1' && (init?.method === undefined || init.method === 'GET')) {
        return Promise.resolve(jsonResponse(200, confirmed ? CONFIRMED_PAYMENT : OPEN_PAYMENT))
      }
      if (url === '/api/v1/refunds?payment_id=pay_1' && (init?.method === undefined || init.method === 'GET')) {
        return Promise.resolve(jsonResponse(200, { data: [], has_more: false }))
      }
      if (url === '/api/v1/risk/assessments?payment_id=pay_1' && (init?.method === undefined || init.method === 'GET')) {
        return Promise.resolve(jsonResponse(200, { data: [], has_more: false }))
      }
      if (url === '/api/v1/payments/pay_1/confirm' && init?.method === 'POST') {
        confirmed = true
        return Promise.resolve(jsonResponse(200, CONFIRMED_PAYMENT))
      }
      throw new Error(`unexpected fetch ${url} ${init?.method}`)
    })
    vi.stubGlobal('fetch', fetchMock)

    renderDetail()
    await screen.findByText('Order 9')
    await userEvent.click(screen.getByRole('button', { name: /Pay ₹5,000.00/ }))

    await waitFor(() => expect(screen.getAllByText('Succeeded').length).toBeGreaterThan(0))
    const attemptList = screen.getByText(/visa/).closest('li')
    expect(attemptList && within(attemptList).getByText('Succeeded')).toBeTruthy()
  })

  it('refunds a succeeded payment and shows it in the refund list', async () => {
    const SUCCEEDED_PAYMENT = {
      ...OPEN_PAYMENT,
      status: 'succeeded',
      fee_amount: 10000,
      net_amount: 490000,
      attempts: [
        {
          id: 'att_1',
          method: 'card',
          status: 'succeeded',
          failure_code: null,
          card: { brand: 'visa', last4: '4242' },
          created_at: '2026-11-27T09:31:00Z',
          completed_at: '2026-11-27T09:31:00Z',
        },
      ],
    }
    let refunded = false
    const fetchMock = vi.fn((url: string, init?: RequestInit) => {
      if (url === '/api/v1/payments/pay_1' && (init?.method === undefined || init.method === 'GET')) {
        return Promise.resolve(
          jsonResponse(200, refunded ? { ...SUCCEEDED_PAYMENT, amount_refunded: 500000 } : SUCCEEDED_PAYMENT),
        )
      }
      if (url === '/api/v1/refunds?payment_id=pay_1' && (init?.method === undefined || init.method === 'GET')) {
        return Promise.resolve(
          jsonResponse(
            200,
            refunded
              ? {
                  data: [
                    {
                      id: 're_1',
                      payment_id: 'pay_1',
                      amount: 500000,
                      reason: 'requested_by_customer',
                      status: 'succeeded',
                      created_at: '2026-11-27T09:40:00Z',
                    },
                  ],
                  has_more: false,
                }
              : { data: [], has_more: false },
          ),
        )
      }
      if (url === '/api/v1/risk/assessments?payment_id=pay_1' && (init?.method === undefined || init.method === 'GET')) {
        return Promise.resolve(jsonResponse(200, { data: [], has_more: false }))
      }
      if (url === '/api/v1/refunds' && init?.method === 'POST') {
        refunded = true
        return Promise.resolve(
          jsonResponse(200, {
            id: 're_1',
            payment_id: 'pay_1',
            amount: 500000,
            reason: 'requested_by_customer',
            status: 'succeeded',
            created_at: '2026-11-27T09:40:00Z',
          }),
        )
      }
      throw new Error(`unexpected fetch ${url} ${init?.method}`)
    })
    vi.stubGlobal('fetch', fetchMock)

    renderDetail()
    await screen.findByText('Order 9')
    expect(screen.getByText('No refunds yet.')).toBeTruthy()

    await userEvent.type(screen.getByLabelText('Reason'), 'requested_by_customer')
    await userEvent.click(screen.getByRole('button', { name: 'Refund' }))

    expect(await screen.findByText('requested_by_customer', { selector: 'span' })).toBeTruthy()
  })

  it('shows an error when the payment cannot be loaded', async () => {
    vi.stubGlobal('fetch', vi.fn(() => Promise.resolve({ ok: false, status: 404, text: () => Promise.resolve('{"error":{"type":"invalid_request_error","code":"not_found","message":"Payment not found","param":null,"request_id":null}}') })))

    renderDetail()

    expect(await screen.findByText('Could not load this payment.')).toBeTruthy()
  })
})
