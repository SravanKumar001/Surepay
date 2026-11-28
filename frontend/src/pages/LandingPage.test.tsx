import { describe, expect, it } from 'vitest'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { LandingPage } from './LandingPage'

describe('LandingPage', () => {
  it('shows the brand, the sandbox note and links to sign in and register', () => {
    render(
      <MemoryRouter>
        <LandingPage />
      </MemoryRouter>,
    )

    expect(screen.getAllByText('SurePay').length).toBeGreaterThan(0)
    expect(screen.getByText(/Sandbox: no real money moves/)).toBeTruthy()
    for (const link of screen.getAllByRole('link', { name: 'Sign in' })) {
      expect(link.getAttribute('href')).toBe('/login')
    }
    expect(screen.getByRole('link', { name: 'Create a sandbox account' }).getAttribute('href')).toBe('/register')
  })
})
