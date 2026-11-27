import { afterEach, describe, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { RiskPage } from './RiskPage'

function jsonResponse(status: number, body: unknown) {
  return { ok: status < 300, status, text: () => Promise.resolve(JSON.stringify(body)) }
}

const RULES = [
  { type: 'amount_threshold', enabled: true, action: 'flag', threshold_amount: 10000000, threshold_count: null, window_seconds: null, updated_at: '2026-11-27T00:00:00Z' },
  { type: 'attempt_velocity', enabled: true, action: 'flag', threshold_amount: null, threshold_count: 10, window_seconds: 600, updated_at: '2026-11-27T00:00:00Z' },
  { type: 'decline_velocity', enabled: true, action: 'block', threshold_amount: null, threshold_count: 5, window_seconds: 600, updated_at: '2026-11-27T00:00:00Z' },
  { type: 'blocklist', enabled: true, action: 'block', threshold_amount: null, threshold_count: null, window_seconds: null, updated_at: '2026-11-27T00:00:00Z' },
]

afterEach(() => {
  vi.unstubAllGlobals()
})

function renderRisk() {
  return render(
    <MemoryRouter>
      <RiskPage />
    </MemoryRouter>,
  )
}

describe('RiskPage', () => {
  it('loads rules, blocklist and the review queue', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string) => {
        if (url === '/api/v1/risk/rules') return Promise.resolve(jsonResponse(200, RULES))
        if (url === '/api/v1/risk/blocklist') return Promise.resolve(jsonResponse(200, []))
        if (url.startsWith('/api/v1/risk/assessments')) {
          return Promise.resolve(jsonResponse(200, { data: [], has_more: false }))
        }
        throw new Error(`unexpected fetch ${url}`)
      }),
    )

    renderRisk()

    expect(await screen.findByText('Amount above threshold')).toBeTruthy()
    expect(screen.getByText('Declines on one instrument')).toBeTruthy()
    expect(screen.getByText('Nothing blocked yet.')).toBeTruthy()
    expect(screen.getByText('Nothing to review.')).toBeTruthy()
  })

  it('marks a flagged assessment safe', async () => {
    let reviewed = false
    vi.stubGlobal(
      'fetch',
      vi.fn((url: string, init?: RequestInit) => {
        if (url === '/api/v1/risk/rules') return Promise.resolve(jsonResponse(200, RULES))
        if (url === '/api/v1/risk/blocklist') return Promise.resolve(jsonResponse(200, []))
        if (url === '/api/v1/risk/assessments?review_status=open') {
          return Promise.resolve(
            jsonResponse(200, {
              data: reviewed
                ? []
                : [
                    {
                      id: 'risk_1',
                      attempt_id: 'att_1',
                      payment_id: 'pay_1',
                      instrument_fingerprint: 'fp',
                      outcome: 'flag',
                      matched_rules: ['amount_threshold'],
                      review_status: 'open',
                      reviewed_at: null,
                      reviewed_by: null,
                      created_at: '2026-11-27T09:30:00Z',
                    },
                  ],
              has_more: false,
            }),
          )
        }
        if (url === '/api/v1/risk/assessments/risk_1/review' && init?.method === 'POST') {
          reviewed = true
          return Promise.resolve(
            jsonResponse(200, {
              id: 'risk_1',
              attempt_id: 'att_1',
              payment_id: 'pay_1',
              instrument_fingerprint: 'fp',
              outcome: 'flag',
              matched_rules: ['amount_threshold'],
              review_status: 'safe',
              reviewed_at: '2026-11-27T09:31:00Z',
              reviewed_by: 'usr_1',
              created_at: '2026-11-27T09:30:00Z',
            }),
          )
        }
        throw new Error(`unexpected fetch ${url} ${init?.method}`)
      }),
    )

    renderRisk()
    expect(await screen.findByText('pay_1')).toBeTruthy()

    await userEvent.click(screen.getByRole('button', { name: 'Mark safe' }))

    await waitFor(() => expect(screen.getByText('Nothing to review.')).toBeTruthy())
  })
})
