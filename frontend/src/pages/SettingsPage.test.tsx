import { afterEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { AuthProvider } from '../auth/AuthContext'
import { SettingsPage } from './SettingsPage'

function jsonResponse(status: number, body: unknown) {
  return { ok: status < 300, status, text: () => Promise.resolve(JSON.stringify(body)) }
}

const ME = { user_id: 'usr_1', merchant_id: 'mer_1', email: 'owner@example.com', role: 'owner' }
const PROFILE = { id: 'mer_1', name: 'Acme Pvt Ltd', card_fee_bps: 200, upi_fee_bps: 0, created_at: '2026-01-01T00:00:00Z' }

afterEach(() => {
  vi.unstubAllGlobals()
})

function renderSettingsPage() {
  return render(
    <MemoryRouter initialEntries={['/app/settings']}>
      <AuthProvider>
        <SettingsPage />
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('SettingsPage', () => {
  it('shows the business profile converted from basis points to a percentage', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) => {
        if (url === '/api/v1/auth/me') return Promise.resolve(jsonResponse(200, ME))
        if (url === '/api/v1/merchants/me') return Promise.resolve(jsonResponse(200, PROFILE))
        throw new Error(`unexpected fetch ${url}`)
      }),
    )

    renderSettingsPage()

    expect(await screen.findAllByText('Acme Pvt Ltd')).not.toHaveLength(0)
    expect(screen.getByText('owner@example.com')).toBeTruthy()
    expect(screen.getByText('2.00%')).toBeTruthy()
    expect(screen.getByText('0.00%')).toBeTruthy()
  })

  it('edits the card fee and sends it back in basis points', async () => {
    const fetchMock = vi.fn((url: string, init?: RequestInit) => {
      if (url === '/api/v1/auth/me') return Promise.resolve(jsonResponse(200, ME))
      if (url === '/api/v1/merchants/me' && init?.method === 'GET')
        return Promise.resolve(jsonResponse(200, PROFILE))
      if (url === '/api/v1/merchants/me' && init?.method === 'PATCH') {
        expect(JSON.parse(init.body as string)).toEqual({ name: 'Acme Pvt Ltd', card_fee_bps: 150, upi_fee_bps: 0 })
        return Promise.resolve(jsonResponse(200, { ...PROFILE, card_fee_bps: 150 }))
      }
      throw new Error(`unexpected fetch ${url} ${init?.method}`)
    })
    vi.stubGlobal('fetch', fetchMock)

    renderSettingsPage()
    await screen.findAllByText('Acme Pvt Ltd')
    await userEvent.click(screen.getByRole('button', { name: 'Edit' }))

    const cardFeeInput = screen.getByLabelText('Card fee (%)')
    await userEvent.clear(cardFeeInput)
    await userEvent.type(cardFeeInput, '1.5')
    await userEvent.click(screen.getByRole('button', { name: 'Save' }))

    await waitFor(() => expect(screen.getByText('1.50%')).toBeTruthy())
  })
})
