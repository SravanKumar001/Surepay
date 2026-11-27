import { useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { getAnalyticsSummary, getAnalyticsTimeseries, type AnalyticsSummary, type Timeseries } from '../api/analytics'
import { listPayments, type Payment } from '../api/payments'
import { addDays, formatDate, formatMoney, kolkataToday } from '../format'
import { Button } from '../components/Button'
import { Field } from '../components/Field'
import { StatusTag } from '../components/StatusTag'
import { DailyRevenueChart } from '../components/DailyRevenueChart'
import { MethodBreakdown } from '../components/MethodBreakdown'
import styles from './AppHome.module.css'

type Load =
  | { phase: 'loading' }
  | { phase: 'error'; message: string }
  | { phase: 'ready'; summary: AnalyticsSummary; series: Timeseries; recent: Payment[] }

const PRESETS = [
  { label: 'Last 7 days', days: 7 },
  { label: 'Last 30 days', days: 30 },
  { label: 'Last 90 days', days: 90 },
]

function rangeFromParams(params: URLSearchParams): { from: string; to: string } {
  const to = params.get('to') ?? kolkataToday()
  const from = params.get('from') ?? addDays(to, -29)
  return { from, to }
}

function formatPercent(value: number | null): string {
  return value == null ? '—' : `${(value * 100).toFixed(1)}%`
}

function formatOptionalMoney(value: number | null): string {
  return value == null ? '—' : formatMoney(value)
}

export function AppHome() {
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const { from, to } = rangeFromParams(searchParams)
  const [load, setLoad] = useState<Load>({ phase: 'loading' })
  const [reloadToken, setReloadToken] = useState(0)

  useEffect(() => {
    let active = true
    Promise.all([getAnalyticsSummary(from, to), getAnalyticsTimeseries(from, to), listPayments({})])
      .then(([summary, series, recent]) => {
        if (active) setLoad({ phase: 'ready', summary, series, recent: recent.data.slice(0, 5) })
      })
      .catch(() => {
        if (active) setLoad({ phase: 'error', message: 'Could not load the overview.' })
      })
    return () => {
      active = false
    }
  }, [from, to, reloadToken])

  function applyRange(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const next = new URLSearchParams()
    next.set('from', (form.get('from') as string) || addDays(kolkataToday(), -29))
    next.set('to', (form.get('to') as string) || kolkataToday())
    setSearchParams(next)
  }

  function applyPreset(days: number) {
    const to = kolkataToday()
    const next = new URLSearchParams()
    next.set('from', addDays(to, -(days - 1)))
    next.set('to', to)
    setSearchParams(next)
  }

  const hasActivity =
    load.phase === 'ready' &&
    (load.summary.gross_volume > 0 || load.summary.refund_volume > 0 || load.summary.payment_count > 0)

  return (
    <div>
      <div className={styles.pageHeader}>
        <h1 className={styles.pageTitle}>Overview</h1>
      </div>

      <form className={styles.rangeForm} onSubmit={applyRange}>
        <div className={styles.presets}>
          {PRESETS.map((preset) => (
            <Button key={preset.days} type="button" variant="quiet" onClick={() => applyPreset(preset.days)}>
              {preset.label}
            </Button>
          ))}
        </div>
        <div className={styles.customRange}>
          <Field label="From" name="from" type="date" defaultValue={from} max={to} />
          <Field label="To" name="to" type="date" defaultValue={to} max={kolkataToday()} />
          <Button type="submit" variant="secondary">
            Apply
          </Button>
        </div>
      </form>

      {load.phase === 'loading' && (
        <div className={styles.skeleton} aria-hidden="true">
          <div className={styles.skeletonRow} />
          <div className={styles.skeletonRow} />
        </div>
      )}

      {load.phase === 'error' && (
        <div className={styles.statusLine} data-kind="error">
          <p>{load.message}</p>
          <Button variant="secondary" onClick={() => setReloadToken((t) => t + 1)}>
            Retry
          </Button>
        </div>
      )}

      {load.phase === 'ready' && (
        <>
          <div className={styles.figures}>
            <div className={styles.figure}>
              <span className={styles.figureLabel}>Gross volume</span>
              <span className={styles.figureValue}>{formatMoney(load.summary.gross_volume)}</span>
            </div>
            <div className={styles.figure}>
              <span className={styles.figureLabel}>Refunds</span>
              <span className={styles.figureValue}>{formatMoney(load.summary.refund_volume)}</span>
            </div>
            <div className={styles.figure}>
              <span className={styles.figureLabel}>Fees</span>
              <span className={styles.figureValue}>{formatMoney(load.summary.fees)}</span>
            </div>
            <div className={styles.figure}>
              <span className={styles.figureLabel}>Net volume</span>
              <span className={styles.figureValue}>{formatMoney(load.summary.net_volume)}</span>
            </div>
            <div className={styles.figure}>
              <span className={styles.figureLabel}>Successful payments</span>
              <span className={styles.figureValue}>{load.summary.payment_count.toLocaleString('en-IN')}</span>
            </div>
            <div className={styles.figure}>
              <span className={styles.figureLabel}>Success rate</span>
              <span className={styles.figureValue}>{formatPercent(load.summary.success_rate)}</span>
            </div>
            <div className={styles.figure}>
              <span className={styles.figureLabel}>Average payment</span>
              <span className={styles.figureValue}>{formatOptionalMoney(load.summary.average_payment)}</span>
            </div>
          </div>

          {!hasActivity && (
            <p className={styles.emptyRange}>
              No activity between {from} and {to}.{' '}
              <button type="button" className={styles.linkButton} onClick={() => applyPreset(30)}>
                Try the last 30 days
              </button>
            </p>
          )}

          <section className={styles.section}>
            <h2 className={styles.sectionTitle}>Revenue</h2>
            <DailyRevenueChart points={load.series.data} />
          </section>

          <section className={styles.section}>
            <h2 className={styles.sectionTitle}>Transactions by method</h2>
            <MethodBreakdown rows={load.summary.by_method} />
          </section>

          <section className={styles.section}>
            <h2 className={styles.sectionTitle}>Recent payments</h2>
            {load.recent.length === 0 ? (
              <p className={styles.empty}>No payments yet. Create one to get started.</p>
            ) : (
              <table className={styles.table}>
                <thead>
                  <tr>
                    <th>ID</th>
                    <th>Created</th>
                    <th>Status</th>
                    <th className={styles.numeric}>Amount</th>
                  </tr>
                </thead>
                <tbody>
                  {load.recent.map((payment) => (
                    <tr
                      key={payment.id}
                      className={styles.row}
                      onClick={() => void navigate(`/app/payments/${payment.id}`)}
                    >
                      <td className={styles.mono}>
                        <Link to={`/app/payments/${payment.id}`} onClick={(e) => e.stopPropagation()}>
                          {payment.id}
                        </Link>
                      </td>
                      <td>{formatDate(payment.created_at)}</td>
                      <td>
                        <StatusTag status={payment.status} />
                      </td>
                      <td className={styles.numeric}>{formatMoney(payment.amount)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>
        </>
      )}
    </div>
  )
}
