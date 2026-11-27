import type { MethodBreakdown as MethodBreakdownRow } from '../api/analytics'
import { formatMoney } from '../format'
import styles from './MethodBreakdown.module.css'

const METHOD_LABEL: Record<string, string> = { card: 'Card', upi: 'UPI' }

/** Succeeded payments split by method (docs/PRODUCT.md FR-ANL "split by method"). */
export function MethodBreakdown({ rows }: { rows: MethodBreakdownRow[] }) {
  if (rows.length === 0) {
    return <p className={styles.empty}>No succeeded payments in this range yet.</p>
  }

  const max = Math.max(...rows.map((r) => r.gross_volume), 1)

  return (
    <div className={styles.list} role="table" aria-label="Succeeded payments by method">
      {rows.map((row, index) => (
        <div className={styles.row} role="row" key={row.method}>
          <span className={styles.label} role="cell">
            {METHOD_LABEL[row.method] ?? row.method}
          </span>
          <div className={styles.barTrack} role="cell">
            <div
              className={index === 0 ? styles.barPrimary : styles.barSecondary}
              style={{ width: `${(row.gross_volume / max) * 100}%` }}
            />
          </div>
          <span className={styles.value} role="cell">
            {formatMoney(row.gross_volume)} · {row.count} {row.count === 1 ? 'payment' : 'payments'}
          </span>
        </div>
      ))}
    </div>
  )
}
