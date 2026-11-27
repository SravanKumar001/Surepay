import { useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import {
  createPayment,
  exportPaymentsUrl,
  listPayments,
  type Payment,
  type PaymentFilters,
} from '../api/payments'
import { ApiError } from '../api/client'
import { formatDate, formatMoney } from '../format'
import { Button } from '../components/Button'
import { Field } from '../components/Field'
import { StatusTag } from '../components/StatusTag'
import styles from './PaymentsListPage.module.css'

type Load =
  | { phase: 'loading' }
  | { phase: 'error'; message: string }
  | { phase: 'ready'; data: Payment[]; hasMore: boolean }

function filtersFromParams(params: URLSearchParams): PaymentFilters {
  return {
    status: params.get('status') ?? undefined,
    method: params.get('method') ?? undefined,
    q: params.get('q') ?? undefined,
    amountGte: params.get('amount_gte') ? Number(params.get('amount_gte')) : undefined,
    amountLte: params.get('amount_lte') ? Number(params.get('amount_lte')) : undefined,
  }
}

export function PaymentsListPage() {
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const filters = filtersFromParams(searchParams)
  const [cursorStack, setCursorStack] = useState<string[]>([])
  const [load, setLoad] = useState<Load>({ phase: 'loading' })
  const [creating, setCreating] = useState(false)
  const [createError, setCreateError] = useState<string | null>(null)
  const [showNewForm, setShowNewForm] = useState(false)

  const cursor = cursorStack[cursorStack.length - 1]

  useEffect(() => {
    let active = true
    listPayments(filters, cursor)
      .then((page) => {
        if (active) setLoad({ phase: 'ready', data: page.data, hasMore: page.has_more })
      })
      .catch(() => {
        if (active) setLoad({ phase: 'error', message: 'Could not load payments.' })
      })
    return () => {
      active = false
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [searchParams, cursor])

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const next = new URLSearchParams()
    for (const key of ['status', 'method', 'q', 'amount_gte', 'amount_lte']) {
      const value = (form.get(key) as string | null)?.trim()
      if (value) next.set(key, value)
    }
    setCursorStack([])
    setSearchParams(next)
  }

  function clearFilters() {
    setCursorStack([])
    setSearchParams(new URLSearchParams())
  }

  const hasFilters = Boolean(filters.status || filters.method || filters.q || filters.amountGte || filters.amountLte)

  async function onCreate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const rupees = Number(form.get('amount'))
    const description = (form.get('description') as string) || undefined
    setCreating(true)
    setCreateError(null)
    try {
      const payment = await createPayment(Math.round(rupees * 100), description)
      void navigate(`/app/payments/${payment.id}`)
    } catch (error) {
      setCreateError(error instanceof ApiError ? error.message : 'Could not create the payment.')
    } finally {
      setCreating(false)
    }
  }

  return (
    <div>
      <div className={styles.pageHeader}>
        <h1 className={styles.pageTitle}>Payments</h1>
        <Button onClick={() => setShowNewForm((v) => !v)}>
          {showNewForm ? 'Close' : 'New payment'}
        </Button>
      </div>

      {showNewForm && (
        <form className={styles.newForm} onSubmit={(e) => void onCreate(e)}>
          {createError && (
            <p className={styles.statusLine} data-kind="error">
              {createError}
            </p>
          )}
          <Field label="Amount (₹)" name="amount" type="number" step="0.01" min="1" max="1000000" required />
          <Field label="Description" name="description" />
          <Button type="submit" busy={creating}>
            {creating ? 'Creating…' : 'Create payment'}
          </Button>
        </form>
      )}

      <form className={styles.filters} onSubmit={applyFilters}>
        <Field label="Search (payment ID or email)" name="q" defaultValue={filters.q} />
        <label className={styles.selectField}>
          <span className={styles.selectLabel}>Status</span>
          <select name="status" defaultValue={filters.status ?? ''}>
            <option value="">All</option>
            <option value="requires_payment_method">Awaiting payment method</option>
            <option value="processing">Processing</option>
            <option value="succeeded">Succeeded</option>
            <option value="canceled">Canceled</option>
          </select>
        </label>
        <label className={styles.selectField}>
          <span className={styles.selectLabel}>Method</span>
          <select name="method" defaultValue={filters.method ?? ''}>
            <option value="">All</option>
            <option value="card">Card</option>
            <option value="upi">UPI</option>
          </select>
        </label>
        <Field label="Min amount (₹)" name="amount_gte" type="number" defaultValue={filters.amountGte} />
        <Field label="Max amount (₹)" name="amount_lte" type="number" defaultValue={filters.amountLte} />
        <div className={styles.filterActions}>
          <Button type="submit" variant="secondary">
            Apply
          </Button>
          {hasFilters && (
            <Button type="button" variant="quiet" onClick={clearFilters}>
              Clear filters
            </Button>
          )}
        </div>
      </form>

      {load.phase === 'ready' && (
        <a className={styles.exportLink} href={exportPaymentsUrl(filters)}>
          Export CSV
        </a>
      )}

      {load.phase === 'loading' && (
        <div className={styles.skeletonTable}>
          <div className={styles.skeletonRow} />
          <div className={styles.skeletonRow} />
          <div className={styles.skeletonRow} />
        </div>
      )}

      {load.phase === 'error' && (
        <p className={styles.statusLine} data-kind="error">
          {load.message}
        </p>
      )}

      {load.phase === 'ready' && load.data.length === 0 && !hasFilters && (
        <p className={styles.empty}>No payments yet. Create one to get started.</p>
      )}

      {load.phase === 'ready' && load.data.length === 0 && hasFilters && (
        <p className={styles.empty}>
          No payments match these filters.{' '}
          <button type="button" className={styles.linkButton} onClick={clearFilters}>
            Clear filters
          </button>
        </p>
      )}

      {load.phase === 'ready' && load.data.length > 0 && (
        <>
          <table className={styles.table}>
            <thead>
              <tr>
                <th>ID</th>
                <th>Created</th>
                <th>Customer</th>
                <th>Method</th>
                <th>Status</th>
                <th className={styles.amountHeader}>Amount</th>
              </tr>
            </thead>
            <tbody>
              {load.data.map((payment) => (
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
                  <td>{payment.customer_email ?? '—'}</td>
                  <td>{payment.latest_attempt?.method ?? '—'}</td>
                  <td>
                    <StatusTag status={payment.status} />
                  </td>
                  <td className={styles.amount}>{formatMoney(payment.amount)}</td>
                </tr>
              ))}
            </tbody>
          </table>

          <div className={styles.pagination}>
            <Button
              variant="secondary"
              disabled={cursorStack.length === 0}
              onClick={() => setCursorStack((stack) => stack.slice(0, -1))}
            >
              Newer
            </Button>
            <Button
              variant="secondary"
              disabled={!load.hasMore}
              onClick={() => setCursorStack((stack) => [...stack, load.data[load.data.length - 1].id])}
            >
              Older
            </Button>
          </div>
        </>
      )}
    </div>
  )
}
