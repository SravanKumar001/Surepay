import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { listRefunds, type Refund } from '../api/refunds'
import { formatDate, formatMoney } from '../format'
import { Button } from '../components/Button'
import styles from './RefundsListPage.module.css'

type Load =
  | { phase: 'loading' }
  | { phase: 'error'; message: string }
  | { phase: 'ready'; data: Refund[]; hasMore: boolean }

export function RefundsListPage() {
  const [load, setLoad] = useState<Load>({ phase: 'loading' })
  const [loadingMore, setLoadingMore] = useState(false)

  useEffect(() => {
    listRefunds()
      .then((page) => setLoad({ phase: 'ready', data: page.data, hasMore: page.has_more }))
      .catch(() => setLoad({ phase: 'error', message: 'Could not load refunds.' }))
  }, [])

  async function loadMore() {
    if (load.phase !== 'ready' || load.data.length === 0) return
    setLoadingMore(true)
    try {
      const last = load.data[load.data.length - 1]
      const page = await listRefunds(undefined, last.id)
      setLoad({ phase: 'ready', data: [...load.data, ...page.data], hasMore: page.has_more })
    } finally {
      setLoadingMore(false)
    }
  }

  return (
    <div>
      <div className={styles.pageHeader}>
        <h1 className={styles.pageTitle}>Refunds</h1>
      </div>

      {load.phase === 'loading' && <div className={styles.skeleton} />}

      {load.phase === 'error' && (
        <p className={styles.statusLine} data-kind="error">
          {load.message}
        </p>
      )}

      {load.phase === 'ready' && load.data.length === 0 && (
        <p className={styles.empty}>No refunds yet. Refund a succeeded payment from its detail page.</p>
      )}

      {load.phase === 'ready' && load.data.length > 0 && (
        <>
          <table className={styles.table}>
            <thead>
              <tr>
                <th>Refund</th>
                <th>Payment</th>
                <th>Reason</th>
                <th>Created</th>
                <th className={styles.numeric}>Amount</th>
              </tr>
            </thead>
            <tbody>
              {load.data.map((refund) => (
                <tr key={refund.id} className={styles.row}>
                  <td className={styles.mono}>{refund.id}</td>
                  <td className={styles.mono}>
                    <Link to={`/app/payments/${refund.payment_id}`}>{refund.payment_id}</Link>
                  </td>
                  <td>{refund.reason ?? '—'}</td>
                  <td>{formatDate(refund.created_at)}</td>
                  <td className={styles.numeric}>{formatMoney(refund.amount)}</td>
                </tr>
              ))}
            </tbody>
          </table>

          {load.hasMore && (
            <div className={styles.pagination}>
              <Button variant="secondary" busy={loadingMore} onClick={() => void loadMore()}>
                {loadingMore ? 'Loading…' : 'Older'}
              </Button>
            </div>
          )}
        </>
      )}
    </div>
  )
}
