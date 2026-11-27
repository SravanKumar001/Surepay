import { describe, expect, it, vi, afterEach } from 'vitest'
import { render, screen } from '@testing-library/react'
import App from './App'

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('App', () => {
  it('shows the backend as connected once the health check succeeds', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue({ ok: true, json: () => Promise.resolve({ status: 'UP' }) }),
    )

    render(<App />)

    expect(screen.getByText('SurePay')).toBeTruthy()
    expect(await screen.findByText('Connected')).toBeTruthy()
  })

  it('shows the backend as unreachable when the health check fails', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new Error('network error')))

    render(<App />)

    expect(await screen.findByText('Unreachable')).toBeTruthy()
    expect(screen.getByText('network error')).toBeTruthy()
  })
})
