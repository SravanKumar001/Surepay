/** docs/DESIGN.md section 3: money and date formatting. */

const MONEY_FORMAT = new Intl.NumberFormat('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

export function formatMoney(amountInPaise: number): string {
  return `₹${MONEY_FORMAT.format(amountInPaise / 100)}`
}

const DATE_FORMAT = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Asia/Kolkata',
  day: '2-digit',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  hour12: false,
})

export function formatDate(iso: string): string {
  return DATE_FORMAT.format(new Date(iso))
}

const DAY_FORMAT = new Intl.DateTimeFormat('en-GB', {
  timeZone: 'Asia/Kolkata',
  day: '2-digit',
  month: 'short',
})

/** A date-only ("2026-11-27") series point, formatted as "27 Nov" in Asia/Kolkata. */
export function formatDay(isoDate: string): string {
  return DAY_FORMAT.format(new Date(`${isoDate}T00:00:00Z`))
}

/** A whole-rupee amount for an axis tick: no decimals, en-IN grouping. */
export function formatAxisMoney(amountInPaise: number): string {
  return `₹${Math.round(amountInPaise / 100).toLocaleString('en-IN')}`
}

const KOLKATA_DATE = new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Kolkata' })

/** Today's calendar date in Asia/Kolkata, as "2026-11-27" (docs/PRODUCT.md FR-ANL). */
export function kolkataToday(): string {
  return KOLKATA_DATE.format(new Date())
}

/** Adds (or subtracts) whole calendar days to a "2026-11-27" date, with no timezone drift. */
export function addDays(isoDate: string, delta: number): string {
  const date = new Date(`${isoDate}T00:00:00Z`)
  date.setUTCDate(date.getUTCDate() + delta)
  return date.toISOString().slice(0, 10)
}
