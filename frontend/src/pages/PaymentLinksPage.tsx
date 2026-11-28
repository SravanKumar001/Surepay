import { useEffect, useState, type FormEvent } from 'react'
import { createPaymentLink, listPaymentLinks, updatePaymentLink, type PaymentLink } from '../api/paymentLinks'
import { ApiError } from '../api/client'
import { formatDate, formatMoney } from '../format'
import { Button } from '../components/Button'
import { Field } from '../components/Field'
import styles from './PaymentLinksPage.module.css'

type Load = { phase: 'loading' } | { phase: 'error'; message: string } | { phase: 'ready'; data: PaymentLink[] }

export function PaymentLinksPage() {
  const [load, setLoad] = useState<Load>({ phase: 'loading' })
  const [showNewForm, setShowNewForm] = useState(false)
  const [creating, setCreating] = useState(false)
  const [createError, setCreateError] = useState<string | null>(null)
  const [copiedId, setCopiedId] = useState<string | null>(null)

  function reload() {
    return listPaymentLinks().then((page) => setLoad({ phase: 'ready', data: page.data }))
  }

  useEffect(() => {
    reload().catch(() => setLoad({ phase: 'error', message: 'Could not load payment links.' }))
  }, [])

  async function onCreate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const data = new FormData(form)
    const title = data.get('title') as string
    const description = (data.get('description') as string) || undefined
    const rupees = Number(data.get('amount'))
    setCreating(true)
    setCreateError(null)
    try {
      await createPaymentLink(title, description, Math.round(rupees * 100))
      form.reset()
      setShowNewForm(false)
      await reload()
    } catch (error) {
      setCreateError(error instanceof ApiError ? error.message : 'Could not create this link.')
    } finally {
      setCreating(false)
    }
  }

  async function onToggleActive(link: PaymentLink) {
    await updatePaymentLink(link.id, link.title, link.description ?? undefined, !link.active)
    await reload()
  }

  async function onCopy(link: PaymentLink) {
    try {
      await navigator.clipboard?.writeText(link.url)
      setCopiedId(link.id)
      setTimeout(() => setCopiedId((current) => (current === link.id ? null : current)), 2000)
    } catch {
      // Clipboard access can be denied; the URL is still visible and selectable in the table.
    }
  }

  return (
    <div>
      <div className={styles.pageHeader}>
        <h1 className={styles.pageTitle}>Payment links</h1>
        <Button onClick={() => setShowNewForm((v) => !v)}>{showNewForm ? 'Close' : 'New link'}</Button>
      </div>

      {showNewForm && (
        <form className={styles.newForm} onSubmit={(e) => void onCreate(e)}>
          {createError && (
            <p className={styles.statusLine} data-kind="error">
              {createError}
            </p>
          )}
          <Field label="Title" name="title" required placeholder="Tip jar" />
          <Field label="Description" name="description" placeholder="Optional" />
          <Field label="Amount (₹)" name="amount" type="number" step="0.01" min="1" max="1000000" required />
          <Button type="submit" busy={creating}>
            {creating ? 'Creating…' : 'Create link'}
          </Button>
        </form>
      )}

      {load.phase === 'loading' && (
        <div className={styles.skeletonTable}>
          <div className={styles.skeletonRow} />
          <div className={styles.skeletonRow} />
        </div>
      )}

      {load.phase === 'error' && (
        <p className={styles.statusLine} data-kind="error">
          {load.message}
        </p>
      )}

      {load.phase === 'ready' && load.data.length === 0 && (
        <p className={styles.empty}>No payment links yet. Create one to start taking payments without any code.</p>
      )}

      {load.phase === 'ready' && load.data.length > 0 && (
        <table className={styles.table}>
          <thead>
            <tr>
              <th>Title</th>
              <th>Link</th>
              <th>Status</th>
              <th className={styles.amountHeader}>Amount</th>
              <th className={styles.amountHeader}>Collected</th>
              <th>Created</th>
              <th />
            </tr>
          </thead>
          <tbody>
            {load.data.map((link) => (
              <tr key={link.id} className={styles.row}>
                <td>
                  <div className={styles.title}>{link.title}</div>
                  {link.description && <div className={styles.description}>{link.description}</div>}
                </td>
                <td>
                  <button type="button" className={styles.linkButton} onClick={() => void onCopy(link)}>
                    {copiedId === link.id ? 'Copied' : `/l/${link.slug}`}
                  </button>
                </td>
                <td>{link.active ? 'Active' : 'Inactive'}</td>
                <td className={styles.amount}>{formatMoney(link.amount)}</td>
                <td className={styles.amount}>
                  {formatMoney(link.successful_total)}
                  <span className={styles.count}> ({link.successful_count})</span>
                </td>
                <td>{formatDate(link.created_at)}</td>
                <td>
                  <Button variant="quiet" onClick={() => void onToggleActive(link)}>
                    {link.active ? 'Deactivate' : 'Reactivate'}
                  </Button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  )
}
