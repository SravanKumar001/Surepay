import { afterEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { AuthProvider } from '../auth/AuthContext'
import { RegisterPage } from './RegisterPage'

function jsonResponse(status: number, body: unknown) {
  return { ok: status < 300, status, text: () => Promise.resolve(JSON.stringify(body)) }
}

afterEach(() => {
  vi.unstubAllGlobals()
})

function renderRegister() {
  return render(
    <MemoryRouter initialEntries={['/register']}>
      <AuthProvider>
        <RegisterPage />
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('RegisterPage', () => {
  it('shows the duplicate-email error under the email field', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) => {
        if (url === '/api/v1/auth/me') return Promise.resolve(jsonResponse(401, { error: { code: 'unauthenticated' } }))
        return Promise.resolve(
          jsonResponse(409, {
            error: {
              type: 'invalid_request_error',
              code: 'email_already_registered',
              message: 'An account with this email already exists',
              param: 'email',
            },
          }),
        )
      }),
    )

    renderRegister()
    await screen.findByRole('heading', { name: 'SurePay' })
    await userEvent.type(screen.getByLabelText('Business name'), 'Acme Pvt Ltd')
    await userEvent.type(screen.getByLabelText('Email'), 'taken@example.com')
    await userEvent.type(screen.getByLabelText('Password'), 'correct-password-1')
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }))

    expect(await screen.findByText('An account with this email already exists.')).toBeTruthy()
  })

  it('sends business_name, email and password as the request body', async () => {
    const fetchMock = vi.fn((url: string, init?: RequestInit) => {
      if (url === '/api/v1/auth/me') return Promise.resolve(jsonResponse(401, { error: { code: 'unauthenticated' } }))
      if (url === '/api/v1/auth/register') {
        expect(JSON.parse(init?.body as string)).toEqual({
          business_name: 'Acme Pvt Ltd',
          email: 'new@example.com',
          password: 'correct-password-1',
        })
        return Promise.resolve(
          jsonResponse(200, { user_id: 'usr_1', merchant_id: 'mer_1', email: 'new@example.com', role: 'owner' }),
        )
      }
      throw new Error(`unexpected fetch ${url}`)
    })
    vi.stubGlobal('fetch', fetchMock)

    renderRegister()
    await screen.findByRole('heading', { name: 'SurePay' })
    await userEvent.type(screen.getByLabelText('Business name'), 'Acme Pvt Ltd')
    await userEvent.type(screen.getByLabelText('Email'), 'new@example.com')
    await userEvent.type(screen.getByLabelText('Password'), 'correct-password-1')
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }))

    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith('/api/v1/auth/register', expect.anything()))
  })
})
