import { afterEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { AuthProvider } from '../auth/AuthContext'
import { LoginPage } from './LoginPage'

function jsonResponse(status: number, body: unknown) {
  return { ok: status < 300, status, text: () => Promise.resolve(JSON.stringify(body)) }
}

afterEach(() => {
  vi.unstubAllGlobals()
})

function renderLogin() {
  return render(
    <MemoryRouter initialEntries={['/login']}>
      <AuthProvider>
        <LoginPage />
      </AuthProvider>
    </MemoryRouter>,
  )
}

describe('LoginPage', () => {
  it('signs in and shows the business name afterwards would require navigation, so just verify the request shape', async () => {
    const fetchMock = vi.fn((url: string, init?: RequestInit) => {
      if (url === '/api/v1/auth/me') return Promise.resolve(jsonResponse(401, { error: { code: 'unauthenticated' } }))
      if (url === '/api/v1/auth/login') {
        expect(JSON.parse(init?.body as string)).toEqual({ email: 'owner@example.com', password: 'correct-password-1' })
        return Promise.resolve(
          jsonResponse(200, { user_id: 'usr_1', merchant_id: 'mer_1', email: 'owner@example.com', role: 'owner' }),
        )
      }
      throw new Error(`unexpected fetch ${url}`)
    })
    vi.stubGlobal('fetch', fetchMock)

    renderLogin()
    await screen.findByRole('heading', { name: 'SurePay' })

    await userEvent.type(screen.getByLabelText('Email'), 'owner@example.com')
    await userEvent.type(screen.getByLabelText('Password'), 'correct-password-1')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    await waitFor(() => expect(fetchMock).toHaveBeenCalledWith('/api/v1/auth/login', expect.anything()))
  })

  it('shows a generic error on invalid credentials, without saying which field was wrong', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) => {
        if (url === '/api/v1/auth/me') return Promise.resolve(jsonResponse(401, { error: { code: 'unauthenticated' } }))
        return Promise.resolve(
          jsonResponse(401, {
            error: { type: 'invalid_request_error', code: 'invalid_credentials', message: 'x', param: null },
          }),
        )
      }),
    )

    renderLogin()
    await screen.findByRole('heading', { name: 'SurePay' })
    await userEvent.type(screen.getByLabelText('Email'), 'owner@example.com')
    await userEvent.type(screen.getByLabelText('Password'), 'wrong')
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

    expect(await screen.findByText('Incorrect email or password.')).toBeTruthy()
  })
})
