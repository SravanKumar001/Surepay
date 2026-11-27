import { Fragment, useEffect, useState } from 'react'
import { getBalance, listLedgerTransactions, type Balance, type LedgerTransaction } from '../api/ledger'
import { formatDate, formatMoney } from '../format'
import { Button } from '../components/Button'
import styles from './LedgerPage.module.css'

type Load =
  | { phase: 'loading' }
  | { phase: 'error'; message: string }
  | { phase: 'ready'; balance: Balance; transactions: LedgerTransaction[]; hasMore: boolean }

export function LedgerPage() {
  const [load, setLoad] = useState<Load>({ phase: 'loading' })
  const [loadingMore, setLoadingMore] = useState(false)

  useEffect(() => {
    Promise.all([getBalance(), listLedgerTransactions()])
      .then(([balance, page]) =>
        setLoad({ phase: 'ready', balance, transactions: page.data, hasMore: page.has_more }),
      )
      .catch(() => setLoad({ phase: 'error', message: 'Could not load the ledger.' }))
  }, [])

  async function loadMore() {
    if (load.phase !== 'ready' || load.transactions.length === 0) return
    setLoadingMore(true)
    try {
      const last = load.transactions[load.transactions.length - 1]
      const page = await listLedgerTransactions(last.id)
      setLoad({
        phase: 'ready',
        balance: load.balance,
        transactions: [...load.transactions, ...page.data],
        hasMore: page.has_more,
      })
    } finally {
      setLoadingMore(false)
    }
  }

  return (
    <div>
      <div className={styles.pageHeader}>
        <h1 className={styles.pageTitle}>Ledger</h1>
      </div>

      {load.phase === 'loading' && <div className={styles.skeleton} />}

      {load.phase === 'error' && (
        <p className={styles.statusLine} data-kind="error">
          {load.message}
        </p>
      )}

      {load.phase === 'ready' && (
        <>
          <div className={styles.balance}>
            <span className={styles.balanceLabel}>Balance</span>
            <span className={styles.balanceFigure}>{formatMoney(load.balance.amount)}</span>
          </div>

          {load.transactions.length === 0 ? (
            <p className={styles.empty}>No ledger transactions yet. They appear once a payment succeeds.</p>
          ) : (
            <table className={styles.table}>
              <thead>
                <tr>
                  <th>Transaction</th>
                  <th>Payment</th>
                  <th>Created</th>
                  <th>Account</th>
                  <th className={styles.numeric}>Debit</th>
                  <th className={styles.numeric}>Credit</th>
                </tr>
              </thead>
              <tbody>
                {load.transactions.map((transaction) => (
                  <Fragment key={transaction.id}>
                    {transaction.entries.map((entry, index) => (
                      <tr key={`${transaction.id}-${entry.account}-${index}`} className={styles.row}>
                        {index === 0 && (
                          <>
                            <td className={styles.mono} rowSpan={transaction.entries.length}>
                              {transaction.id}
                            </td>
                            <td className={styles.mono} rowSpan={transaction.entries.length}>
                              {transaction.payment_id}
                            </td>
                            <td rowSpan={transaction.entries.length}>{formatDate(transaction.created_at)}</td>
                          </>
                        )}
                        <td>{entry.account}</td>
                        <td className={styles.numeric}>
                          {entry.direction === 'debit' ? formatMoney(entry.amount) : ''}
                        </td>
                        <td className={styles.numeric}>
                          {entry.direction === 'credit' ? formatMoney(entry.amount) : ''}
                        </td>
                      </tr>
                    ))}
                  </Fragment>
                ))}
              </tbody>
            </table>
          )}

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
