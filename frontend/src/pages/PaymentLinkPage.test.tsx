import { afterEach, describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { PaymentLinkPage } from './PaymentLinkPage'
import { CheckoutPage } from './CheckoutPage'

function jsonResponse(status: number, body: unknown) {
  return { ok: status < 300, status, text: () => Promise.resolve(JSON.stringify(body)) }
}

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('PaymentLinkPage', () => {
  it('creates a session from the link and redirects to the checkout page', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string, init?: RequestInit) => {
        if (url === '/api/checkout/v1/links/tip-jar') {
          return Promise.resolve(
            jsonResponse(200, { title: 'Tip jar', description: null, amount: 10000, currency: 'INR', merchant_name: 'Acme' }),
          )
        }
        if (url === '/api/checkout/v1/links/tip-jar/sessions' && init?.method === 'POST') {
          return Promise.resolve(
            jsonResponse(200, {
              id: 'cs_test_new',
              merchant_name: 'Acme',
              amount: 10000,
              currency: 'INR',
              description: null,
              status: 'open',
              success_url: null,
              cancel_url: null,
              expires_at: '2026-11-27T10:00:00Z',
            }),
          )
        }
        if (url === '/api/checkout/v1/sessions/cs_test_new') {
          return Promise.resolve(
            jsonResponse(200, {
              id: 'cs_test_new',
              merchant_name: 'Acme',
              amount: 10000,
              currency: 'INR',
              description: null,
              status: 'open',
              success_url: null,
              cancel_url: null,
              expires_at: '2026-11-27T10:00:00Z',
            }),
          )
        }
        throw new Error(`unexpected fetch ${url} ${init?.method}`)
      }),
    )

    render(
      <MemoryRouter initialEntries={['/l/tip-jar']}>
        <Routes>
          <Route path="/l/:slug" element={<PaymentLinkPage />} />
          <Route path="/pay/:sessionId" element={<CheckoutPage />} />
        </Routes>
      </MemoryRouter>,
    )

    expect(await screen.findByText('Acme')).toBeTruthy()
  })

  it('shows an error when the link is not available', async () => {
    vi.stubGlobal('fetch', vi.fn(() => Promise.resolve({ ok: false, status: 404, text: () => Promise.resolve('{"error":{"type":"invalid_request_error","code":"not_found","message":"Not found","param":null,"request_id":null}}') })))

    render(
      <MemoryRouter initialEntries={['/l/missing']}>
        <Routes>
          <Route path="/l/:slug" element={<PaymentLinkPage />} />
        </Routes>
      </MemoryRouter>,
    )

    expect(await screen.findByText('This payment link is not available.')).toBeTruthy()
  })
})
