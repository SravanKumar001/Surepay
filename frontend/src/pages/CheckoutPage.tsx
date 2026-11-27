import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useParams } from 'react-router'
import { confirmWithCard, confirmWithUpi, getCheckoutSession, type PublicSession } from '../api/checkout'
import { ApiError } from '../api/client'
import { formatMoney } from '../format'
import { Button } from '../components/Button'
import { Field } from '../components/Field'
import styles from './CheckoutPage.module.css'

type Load = { phase: 'loading' } | { phase: 'error'; message: string } | { phase: 'ready'; session: PublicSession }

const TEST_CARDS = [
  { value: '4242 4242 4242 4242', result: 'Succeeds (Visa)' },
  { value: '5555 5555 5555 4444', result: 'Succeeds (Mastercard)' },
  { value: '4000 0000 0000 0002', result: 'Declined' },
  { value: '4000 0000 0000 9995', result: 'Insufficient funds' },
]
const TEST_UPI = [
  { value: 'success@surepay', result: 'Succeeds in about 3s' },
  { value: 'failure@surepay', result: 'Declined in about 3s' },
]

export function CheckoutPage() {
  const { sessionId } = useParams<{ sessionId: string }>()
  const [load, setLoad] = useState<Load>({ phase: 'loading' })
  const [method, setMethod] = useState<'card' | 'upi'>('card')
  const [actionError, setActionError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const pollRef = useRef<ReturnType<typeof setInterval> | null>(null)

  useEffect(() => {
    if (!sessionId) return
    let active = true
    getCheckoutSession(sessionId)
      .then((session) => {
        if (active) setLoad({ phase: 'ready', session })
      })
      .catch(() => {
        if (active) setLoad({ phase: 'error', message: 'This checkout session could not be found.' })
      })
    return () => {
      active = false
    }
  }, [sessionId])

  const waitingOnUpi =
    load.phase === 'ready' && load.session.status === 'open' && load.session.latest_attempt?.status === 'processing'

  useEffect(() => {
    if (!waitingOnUpi || !sessionId) return
    pollRef.current = setInterval(() => {
      getCheckoutSession(sessionId)
        .then((session) => setLoad({ phase: 'ready', session }))
        .catch(() => {
          // Transient poll failure; the next tick retries.
        })
    }, 2000)
    return () => {
      if (pollRef.current) clearInterval(pollRef.current)
    }
  }, [waitingOnUpi, sessionId])

  useEffect(() => {
    if (load.phase === 'ready' && load.session.status === 'completed' && load.session.success_url) {
      window.location.href = load.session.success_url
    }
  }, [load])

  async function onConfirm(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!sessionId) return
    const form = new FormData(event.currentTarget)
    setBusy(true)
    setActionError(null)
    try {
      const updated =
        method === 'card'
          ? await confirmWithCard(
              sessionId,
              (form.get('number') as string).replace(/\s+/g, ''),
              Number(form.get('exp_month')),
              Number(form.get('exp_year')),
              form.get('cvc') as string,
            )
          : await confirmWithUpi(sessionId, form.get('vpa') as string)
      setLoad({ phase: 'ready', session: updated })
    } catch (error) {
      setActionError(error instanceof ApiError ? error.message : 'Could not confirm this payment.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className={styles.shell}>
      <div className={styles.summary}>
        <p className={styles.sandboxBadge}>Sandbox: no real money moves</p>
        {load.phase === 'ready' && (
          <>
            <h1 className={styles.merchantName}>{load.session.merchant_name}</h1>
            {load.session.description && <p className={styles.description}>{load.session.description}</p>}
            <p className={styles.amount}>{formatMoney(load.session.amount)}</p>
          </>
        )}
        <details className={styles.disclosure}>
          <summary>Test instruments</summary>
          <p className={styles.disclosureLabel}>Cards</p>
          <ul>
            {TEST_CARDS.map((c) => (
              <li key={c.value}>
                <span className={styles.mono}>{c.value}</span> — {c.result}
              </li>
            ))}
          </ul>
          <p className={styles.disclosureLabel}>UPI</p>
          <ul>
            {TEST_UPI.map((u) => (
              <li key={u.value}>
                <span className={styles.mono}>{u.value}</span> — {u.result}
              </li>
            ))}
          </ul>
        </details>
      </div>

      <div className={styles.formSide}>
        {load.phase === 'loading' && <div className={styles.skeleton} />}

        {load.phase === 'error' && <p className={styles.statusLine} data-kind="error">{load.message}</p>}

        {load.phase === 'ready' && load.session.status === 'completed' && (
          <p className={styles.resultMessage}>Payment successful.</p>
        )}

        {load.phase === 'ready' && load.session.status === 'expired' && (
          <p className={styles.resultMessage}>
            This checkout session has expired.
            {load.session.cancel_url && <a href={load.session.cancel_url}> Return to the merchant</a>}
          </p>
        )}

        {waitingOnUpi && (
          <p className={styles.resultMessage}>
            Waiting for your UPI confirmation — this updates on its own once it resolves.
          </p>
        )}

        {load.phase === 'ready' && load.session.status === 'open' && !waitingOnUpi && (
          <form onSubmit={(e) => void onConfirm(e)}>
            {load.session.latest_attempt?.status === 'failed' && (
              <p className={styles.statusLine} data-kind="error">
                {load.session.latest_attempt.method === 'card' ? 'Card declined' : 'UPI declined'}:{' '}
                {load.session.latest_attempt.failure_code}. Try another test instrument.
              </p>
            )}
            {actionError && (
              <p className={styles.statusLine} data-kind="error">
                {actionError}
              </p>
            )}
            <div className={styles.methodToggle} role="group" aria-label="Payment method">
              <Button
                type="button"
                variant={method === 'card' ? 'primary' : 'secondary'}
                onClick={() => setMethod('card')}
              >
                Card
              </Button>
              <Button
                type="button"
                variant={method === 'upi' ? 'primary' : 'secondary'}
                onClick={() => setMethod('upi')}
              >
                UPI
              </Button>
            </div>
            {method === 'card' ? (
              <>
                <Field label="Card number" name="number" required defaultValue="4242 4242 4242 4242" />
                <Field label="Exp. month" name="exp_month" type="number" required defaultValue={12} />
                <Field label="Exp. year" name="exp_year" type="number" required defaultValue={2099} />
                <Field label="CVC" name="cvc" required defaultValue="123" />
              </>
            ) : (
              <Field label="UPI VPA" name="vpa" required defaultValue="success@surepay" />
            )}
            <div className={styles.payButtonRow}>
              <Button type="submit" busy={busy}>
                {busy ? 'Paying…' : `Pay ${formatMoney(load.session.amount)}`}
              </Button>
            </div>
          </form>
        )}
      </div>
    </div>
  )
}
