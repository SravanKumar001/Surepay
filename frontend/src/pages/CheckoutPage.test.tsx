import { afterEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes } from 'react-router'
import { CheckoutPage } from './CheckoutPage'

function jsonResponse(status: number, body: unknown) {
  return { ok: status < 300, status, text: () => Promise.resolve(JSON.stringify(body)) }
}

const OPEN_SESSION = {
  id: 'cs_test_1',
  merchant_name: 'Acme Pvt Ltd',
  amount: 150000,
  currency: 'INR',
  description: 'Order 7',
  status: 'open',
  success_url: null,
  cancel_url: null,
  expires_at: '2026-11-27T10:00:00Z',
}

afterEach(() => {
  vi.unstubAllGlobals()
})

function renderCheckout() {
  return render(
    <MemoryRouter initialEntries={['/pay/cs_test_1']}>
      <Routes>
        <Route path="/pay/:sessionId" element={<CheckoutPage />} />
      </Routes>
    </MemoryRouter>,
  )
}

describe('CheckoutPage', () => {
  it('shows the merchant, amount and sandbox marker, then pays by card', async () => {
    const fetchMock = vi.fn((url: string, init?: RequestInit) => {
      if (url === '/api/checkout/v1/sessions/cs_test_1' && (init?.method === undefined || init.method === 'GET')) {
        return Promise.resolve(jsonResponse(200, OPEN_SESSION))
      }
      if (url === '/api/checkout/v1/sessions/cs_test_1/confirm' && init?.method === 'POST') {
        return Promise.resolve(
          jsonResponse(200, {
            ...OPEN_SESSION,
            status: 'completed',
            latest_attempt: { method: 'card', status: 'succeeded', failure_code: null, card_brand: 'visa', card_last4: '4242' },
          }),
        )
      }
      throw new Error(`unexpected fetch ${url} ${init?.method}`)
    })
    vi.stubGlobal('fetch', fetchMock)

    renderCheckout()

    expect(await screen.findByText('Acme Pvt Ltd')).toBeTruthy()
    expect(screen.getByText('₹1,500.00')).toBeTruthy()
    expect(screen.getByText('Sandbox: no real money moves')).toBeTruthy()

    await userEvent.click(screen.getByRole('button', { name: /Pay ₹1,500.00/ }))

    await waitFor(() => expect(screen.getByText('Payment successful.')).toBeTruthy())
  })

  it('shows a decline reason and allows retry on the same session', async () => {
    let confirmCount = 0
    const fetchMock = vi.fn((url: string, init?: RequestInit) => {
      if (url === '/api/checkout/v1/sessions/cs_test_1' && (init?.method === undefined || init.method === 'GET')) {
        return Promise.resolve(jsonResponse(200, OPEN_SESSION))
      }
      if (url === '/api/checkout/v1/sessions/cs_test_1/confirm' && init?.method === 'POST') {
        confirmCount += 1
        if (confirmCount === 1) {
          return Promise.resolve(
            jsonResponse(200, {
              ...OPEN_SESSION,
              latest_attempt: { method: 'card', status: 'failed', failure_code: 'card_declined' },
            }),
          )
        }
        return Promise.resolve(jsonResponse(200, { ...OPEN_SESSION, status: 'completed' }))
      }
      throw new Error(`unexpected fetch ${url} ${init?.method}`)
    })
    vi.stubGlobal('fetch', fetchMock)

    renderCheckout()
    await screen.findByText('Acme Pvt Ltd')
    await userEvent.click(screen.getByRole('button', { name: /Pay/ }))

    expect(await screen.findByText(/Card declined/)).toBeTruthy()

    await userEvent.click(screen.getByRole('button', { name: /Pay/ }))
    await waitFor(() => expect(screen.getByText('Payment successful.')).toBeTruthy())
  })
})
