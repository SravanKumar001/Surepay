import { useId, useMemo, useState } from 'react'
import type { TimeseriesPoint } from '../api/analytics'
import { formatAxisMoney, formatDay, formatMoney } from '../format'
import styles from './DailyRevenueChart.module.css'

const WIDTH = 800
const HEIGHT = 280
const MARGIN = { top: 8, right: 8, bottom: 28, left: 64 }
const PLOT_WIDTH = WIDTH - MARGIN.left - MARGIN.right
const PLOT_HEIGHT = HEIGHT - MARGIN.top - MARGIN.bottom
const GRID_STEPS = 4

/**
 * Daily gross volume and refunds (docs/DESIGN.md section 8: "Hand-built SVG.
 * Gross volume in --olive-deep, refunds in --olive-muted with a different
 * pattern or direct label... Values on hover and keyboard focus, and an
 * equivalent data table."). Refunds additionally carry a diagonal hatch so
 * the two series never rely on colour alone.
 */
export function DailyRevenueChart({ points }: { points: TimeseriesPoint[] }) {
  const patternId = useId()
  const [activeIndex, setActiveIndex] = useState<number | null>(points.length > 0 ? points.length - 1 : null)

  const maxValue = useMemo(
    () => Math.max(1, ...points.flatMap((p) => [p.gross_volume, p.refund_volume])),
    [points],
  )
  const scale = PLOT_HEIGHT / maxValue

  const groupWidth = points.length > 0 ? PLOT_WIDTH / points.length : PLOT_WIDTH
  const barWidth = Math.max(2, Math.min(22, (groupWidth - 6) / 2))
  const labelEvery = points.length > 10 ? Math.ceil(points.length / 8) : 1

  const active = activeIndex != null ? points[activeIndex] : null

  return (
    <div className={styles.wrap}>
      <div className={styles.readout} aria-live="polite">
        {active ? (
          <>
            <span className={styles.readoutDate}>{formatDay(active.date)}</span>
            <span className={styles.readoutItem}>
              <span className={styles.swatchGross} aria-hidden="true" /> Gross {formatMoney(active.gross_volume)}
            </span>
            <span className={styles.readoutItem}>
              <span className={styles.swatchRefund} aria-hidden="true" /> Refunds {formatMoney(active.refund_volume)}
            </span>
          </>
        ) : (
          <span className={styles.readoutHint}>Hover or focus a bar for that day's figures.</span>
        )}
      </div>

      <svg
        className={styles.svg}
        viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
        role="img"
        aria-label="Daily gross volume and refunds for the selected range. A table equivalent follows this chart."
      >
        <defs>
          <pattern id={patternId} width="6" height="6" patternTransform="rotate(45)" patternUnits="userSpaceOnUse">
            <rect width="6" height="6" fill="var(--olive-muted)" />
            <line x1="0" y1="0" x2="0" y2="6" stroke="var(--linen)" strokeWidth="2" />
          </pattern>
        </defs>

        {Array.from({ length: GRID_STEPS + 1 }, (_, step) => {
          const value = (maxValue / GRID_STEPS) * step
          const y = MARGIN.top + PLOT_HEIGHT - value * scale
          return (
            <g key={step}>
              <line
                x1={MARGIN.left}
                x2={WIDTH - MARGIN.right}
                y1={y}
                y2={y}
                className={styles.gridline}
              />
              <text x={MARGIN.left - 8} y={y} className={styles.axisLabel} textAnchor="end" dominantBaseline="middle">
                {formatAxisMoney(value)}
              </text>
            </g>
          )
        })}

        {points.map((point, index) => {
          const groupX = MARGIN.left + index * groupWidth
          const grossHeight = point.gross_volume * scale
          const refundHeight = point.refund_volume * scale
          const baseline = MARGIN.top + PLOT_HEIGHT
          const grossX = groupX + groupWidth / 2 - barWidth - 1
          const refundX = groupX + groupWidth / 2 + 1
          const showLabel = index % labelEvery === 0

          return (
            <g
              key={point.date}
              className={styles.dayGroup}
              tabIndex={0}
              role="group"
              aria-label={`${formatDay(point.date)}: gross volume ${formatMoney(point.gross_volume)}, refunds ${formatMoney(point.refund_volume)}`}
              onMouseEnter={() => setActiveIndex(index)}
              onFocus={() => setActiveIndex(index)}
              onMouseLeave={() => setActiveIndex(points.length - 1)}
              onBlur={() => setActiveIndex(points.length - 1)}
            >
              <rect
                className={styles.barGross}
                x={grossX}
                y={baseline - grossHeight}
                width={barWidth}
                height={Math.max(0, grossHeight)}
                rx={2}
              />
              <rect
                className={styles.barRefund}
                fill={`url(#${patternId})`}
                x={refundX}
                y={baseline - refundHeight}
                width={barWidth}
                height={Math.max(0, refundHeight)}
                rx={2}
              />
              {showLabel && (
                <text
                  x={groupX + groupWidth / 2}
                  y={HEIGHT - 6}
                  className={styles.axisLabel}
                  textAnchor="middle"
                >
                  {formatDay(point.date)}
                </text>
              )}
            </g>
          )
        })}
      </svg>

      <div className={styles.legend}>
        <span className={styles.legendItem}>
          <span className={styles.swatchGross} aria-hidden="true" /> Gross volume
        </span>
        <span className={styles.legendItem}>
          <span className={styles.swatchRefund} aria-hidden="true" /> Refunds
        </span>
      </div>

      <details className={styles.tableDisclosure}>
        <summary>View as table</summary>
        <table className={styles.table}>
          <caption className={styles.srOnly}>Daily gross volume and refunds</caption>
          <thead>
            <tr>
              <th>Date</th>
              <th className={styles.numeric}>Gross volume</th>
              <th className={styles.numeric}>Refunds</th>
            </tr>
          </thead>
          <tbody>
            {points.map((point) => (
              <tr key={point.date}>
                <td>{formatDay(point.date)}</td>
                <td className={styles.numeric}>{formatMoney(point.gross_volume)}</td>
                <td className={styles.numeric}>{formatMoney(point.refund_volume)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </details>
    </div>
  )
}
