import { afterEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { DeveloperConsolePage } from './DeveloperConsolePage'

function jsonResponse(status: number, body: unknown) {
  return { ok: status < 300, status, text: () => Promise.resolve(JSON.stringify(body)) }
}

afterEach(() => {
  vi.unstubAllGlobals()
})

function renderConsole() {
  return render(
    <MemoryRouter>
      <DeveloperConsolePage />
    </MemoryRouter>,
  )
}

describe('DeveloperConsolePage', () => {
  it('loads empty api keys, endpoints, events and deliveries', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(() => Promise.resolve(jsonResponse(200, { data: [], has_more: false }))),
    )

    renderConsole()

    expect(await screen.findByText('No API keys yet.')).toBeTruthy()
    expect(screen.getByText('No webhook endpoints yet.')).toBeTruthy()
    expect(screen.getByText('No deliveries yet. They appear once an event fires.')).toBeTruthy()
    expect(screen.getByText('No events yet.')).toBeTruthy()
  })

  it('creates an API key and reveals the secret once', async () => {
    let created = false
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string, init?: RequestInit) => {
        if (url === '/api/v1/api_keys' && init?.method === 'POST') {
          created = true
          return Promise.resolve(
            jsonResponse(201, {
              id: 'key_1',
              name: 'Backend integration',
              prefix: 'sk_test_abc',
              last4: 'wxyz',
              secret: 'sk_test_abcverysecret',
              last_used_at: null,
              created_at: '2026-11-28T00:00:00Z',
            }),
          )
        }
        if (url === '/api/v1/api_keys') {
          return Promise.resolve(
            jsonResponse(
              200,
              created
                ? {
                    data: [
                      {
                        id: 'key_1',
                        name: 'Backend integration',
                        prefix: 'sk_test_abc',
                        last4: 'wxyz',
                        last_used_at: null,
                        created_at: '2026-11-28T00:00:00Z',
                      },
                    ],
                    has_more: false,
                  }
                : { data: [], has_more: false },
            ),
          )
        }
        return Promise.resolve(jsonResponse(200, { data: [], has_more: false }))
      }),
    )

    renderConsole()
    await screen.findByText('No API keys yet.')

    await userEvent.type(screen.getByLabelText('Key name'), 'Backend integration')
    await userEvent.click(screen.getByRole('button', { name: 'Create key' }))

    expect(await screen.findByText('sk_test_abcverysecret')).toBeTruthy()
    await waitFor(() => expect(screen.getByText('sk_test_abc…wxyz')).toBeTruthy())
  })
})
