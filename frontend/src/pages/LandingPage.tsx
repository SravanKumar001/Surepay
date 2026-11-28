import { Link } from 'react-router'
import styles from './LandingPage.module.css'

const CAPABILITIES = [
  {
    title: 'Payments & checkout',
    body: 'Card and UPI payments through the API, a hosted checkout page, and reusable payment links — all settling through the same state machine.',
  },
  {
    title: 'Ledger & refunds',
    body: 'Every payment and refund posts a balanced double-entry transaction. The balance is never stored, only derived — it cannot drift from the entries that make it up.',
  },
  {
    title: 'Fraud detection',
    body: 'Deterministic rules on amount, velocity and blocklists, evaluated before every confirm. Every decision names the rule that made it — never an opaque score.',
  },
  {
    title: 'Signed webhooks',
    body: 'At-least-once delivery with a documented retry schedule, HMAC-signed bodies, and a delivery log a merchant can read and resend from.',
  },
  {
    title: 'A developer-first API',
    body: 'Idempotent writes, cursor pagination, scoped API keys and a fixed error shape — the same contract whether you call it from the dashboard or your own backend.',
  },
]

export function LandingPage() {
  return (
    <div className={styles.page}>
      <header className={styles.topbar}>
        <span className={styles.wordmark}>SurePay</span>
        <nav className={styles.topNav} aria-label="Account">
          <Link to="/login" className={styles.navLink}>
            Sign in
          </Link>
          <Link to="/register" className={styles.ctaSmall}>
            Create account
          </Link>
        </nav>
      </header>

      <main>
        <section className={styles.hero}>
          <p className={styles.eyebrow}>Sandbox payment infrastructure</p>
          <h1 className={styles.headline}>The discipline of a private ledger. The reach of a payments API.</h1>
          <p className={styles.lede}>
            SurePay is a sandbox platform for building against a real payment stack — card and UPI payments,
            hosted checkout, refunds, fraud rules, signed webhooks and a double-entry ledger that always balances.
          </p>
          <div className={styles.heroActions}>
            <Link to="/register" className={styles.ctaPrimary}>
              Create a sandbox account
            </Link>
            <Link to="/login" className={styles.ctaSecondary}>
              Sign in
            </Link>
          </div>
          <p className={styles.sandboxNote}>Sandbox: no real money moves. Every number comes from the database.</p>
        </section>

        <section className={styles.statement} aria-label="Capabilities">
          <ol className={styles.capabilityList}>
            {CAPABILITIES.map((capability) => (
              <li key={capability.title} className={styles.capability}>
                <h2 className={styles.capabilityTitle}>{capability.title}</h2>
                <p className={styles.capabilityBody}>{capability.body}</p>
              </li>
            ))}
          </ol>
        </section>
      </main>

      <footer className={styles.footer}>
        <span>SurePay</span>
        <span>Sandbox environment — no real funds move</span>
      </footer>
    </div>
  )
}
