import { useState, type ReactNode } from 'react'
import { NavLink, useLocation, useNavigate } from 'react-router'
import { useAuth } from '../auth/AuthContext'
import { Button } from './Button'
import styles from './AppLayout.module.css'

const NAV_ITEMS = [
  { to: '/app', label: 'Overview' },
  { to: '/app/payments', label: 'Payments' },
  { to: '/app/refunds', label: 'Refunds' },
  { to: '/app/links', label: 'Payment links' },
  { to: '/app/ledger', label: 'Ledger' },
  { to: '/app/risk', label: 'Risk' },
  { to: '/app/developers', label: 'Developers' },
  { to: '/app/settings', label: 'Settings' },
]

export function AppLayout({ children }: { children: ReactNode }) {
  const { state, logout } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [menuOpen, setMenuOpen] = useState(false)
  const email = state.status === 'authenticated' ? state.user.email : ''
  const currentLabel = NAV_ITEMS.find((item) =>
    item.to === '/app' ? location.pathname === '/app' : location.pathname.startsWith(item.to),
  )?.label

  async function onLogout() {
    await logout()
    void navigate('/login')
  }

  return (
    <div className={styles.shell}>
      <nav className={styles.sidebar} aria-label="Primary">
        <div className={styles.sidebarHead}>
          <span className={styles.wordmark}>SurePay</span>
          <button
            type="button"
            className={styles.menuToggle}
            aria-expanded={menuOpen}
            aria-controls="primary-nav-list"
            onClick={() => setMenuOpen((open) => !open)}
          >
            {currentLabel ?? 'Menu'}
            <span className={styles.menuToggleMark} aria-hidden="true" />
          </button>
        </div>
        <ul id="primary-nav-list" className={`${styles.navList} ${menuOpen ? styles.navListOpen : ''}`}>
          {NAV_ITEMS.map((item) => (
            <li key={item.to}>
              <NavLink
                to={item.to}
                end={item.to === '/app'}
                className={({ isActive }) => `${styles.navLink} ${isActive ? styles.navLinkActive : ''}`}
                onClick={() => setMenuOpen(false)}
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
