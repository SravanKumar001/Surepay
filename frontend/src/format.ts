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
