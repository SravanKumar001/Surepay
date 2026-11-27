import type { ReactNode } from 'react'
import { NavLink, useNavigate } from 'react-router'
import { useAuth } from '../auth/AuthContext'
import { Button } from './Button'
import styles from './AppLayout.module.css'

const NAV_ITEMS = [
  { to: '/app', label: 'Overview' },
  { to: '/app/payments', label: 'Payments' },
  { to: '/app/refunds', label: 'Refunds' },
  { to: '/app/ledger', label: 'Ledger' },
  { to: '/app/risk', label: 'Risk' },
  { to: '/app/developers', label: 'Developers' },
  { to: '/app/settings', label: 'Settings' },
]

export function AppLayout({ children }: { children: ReactNode }) {
  const { state, logout } = useAuth()
  const navigate = useNavigate()
  const email = state.status === 'authenticated' ? state.user.email : ''

  async function onLogout() {
    await logout()
    void navigate('/login')
  }

  return (
    <div className={styles.shell}>
      <nav className={styles.sidebar} aria-label="Primary">
        <span className={styles.wordmark}>SurePay</span>
        <ul className={styles.navList}>
          {NAV_ITEMS.map((item) => (
            <li key={item.to}>
              <NavLink
                to={item.to}
                end={item.to === '/app'}
                className={({ isActive }) => `${styles.navLink} ${isActive ? styles.navLinkActive : ''}`}
              >
                {item.label}
              </NavLink>
            </li>
          ))}
        </ul>
        <div className={styles.account}>
          <div className={styles.accountLine}>
            <span className={styles.email}>{email}</span>
            <span className={styles.sandbox}>Sandbox</span>
          </div>
          <Button variant="quiet" onClick={() => void onLogout()}>
            Log out
          </Button>
        </div>
      </nav>
      <main className={styles.content}>{children}</main>
    </div>
  )
}
