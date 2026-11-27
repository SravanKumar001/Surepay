import { useEffect, useState } from 'react'
import { fetchHealth } from './api/health'
import styles from './App.module.css'

type State =
  | { phase: 'loading' }
  | { phase: 'up' }
  | { phase: 'down'; message: string }

export default function App() {
  const [state, setState] = useState<State>({ phase: 'loading' })

  useEffect(() => {
    const controller = new AbortController()
    fetchHealth(controller.signal)
      .then((health) => {
        setState(health.status === 'UP' ? { phase: 'up' } : { phase: 'down', message: health.status })
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return
        setState({ phase: 'down', message: error instanceof Error ? error.message : 'Unknown error' })
      })
    return () => controller.abort()
  }, [])

  return (
    <main className={styles.page}>
      <section className={styles.panel}>
        <h1 className={styles.title}>SurePay</h1>
        <span className={styles.sandbox}>Sandbox &mdash; no real money moves</span>
        <hr className={styles.rule} />
        <div className={styles.row}>
          <span className={styles.label}>Backend</span>
          <StatusValue state={state} />
        </div>
        {state.phase === 'down' && <p className={styles.hint}>{state.message}</p>}
      </section>
    </main>
  )
}

function StatusValue({ state }: { state: State }) {
  if (state.phase === 'loading') {
    return (
      <span className={styles.pending} role="status">
        <span className={styles.statusDot} aria-hidden="true" />
        Checking&hellip;
      </span>
    )
  }
  if (state.phase === 'up') {
    return (
      <span className={styles.up} role="status">
        <span className={styles.statusDot} aria-hidden="true" />
        Connected
      </span>
    )
  }
  return (
    <span className={styles.down} role="status">
      <span className={styles.statusDot} aria-hidden="true" />
      Unreachable
    </span>
  )
}
