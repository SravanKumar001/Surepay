import { useEffect, useState, type FormEvent } from 'react'
import { useParams } from 'react-router'
import {
  cancelPayment,
  confirmWithCard,
  confirmWithUpi,
  getPayment,
  type Payment,
} from '../api/payments'
import { createRefund, listRefunds, type Refund } from '../api/refunds'
import { listRiskAssessments, type RiskAssessment } from '../api/risk'
import { ApiError } from '../api/client'
import { formatDate, formatMoney } from '../format'
import { Button } from '../components/Button'
import { Field } from '../components/Field'
import { StatusTag } from '../components/StatusTag'
import styles from './PaymentDetailPage.module.css'

type Load =
  | { phase: 'loading' }
  | { phase: 'error'; message: string }
  | { phase: 'ready'; payment: Payment; refunds: Refund[]; riskAssessments: RiskAssessment[] }

export function PaymentDetailPage() {
  const { id } = useParams<{ id: string }>()
  const [load, setLoad] = useState<Load>({ phase: 'loading' })
  const [method, setMethod] = useState<'card' | 'upi'>('card')
  const [actionError, setActionError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [refundError, setRefundError] = useState<string | null>(null)
  const [refunding, setRefunding] = useState(false)

  function reload(paymentId: string) {
    return Promise.all([
      getPayment(paymentId),
      listRefunds(paymentId),
      listRiskAssessments({ paymentId }),
    ]).then(([payment, refundList, riskList]) =>
      setLoad({ phase: 'ready', payment, refunds: refundList.data, riskAssessments: riskList.data }),
    )
  }

  useEffect(() => {
    if (!id) return
    let active = true
    reload(id).catch(() => {
      if (active) setLoad({ phase: 'error', message: 'Could not load this payment.' })
    })
    return () => {
      active = false
    }
  }, [id])

  async function onConfirm(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!id) return
    const form = new FormData(event.currentTarget)
    setBusy(true)
    setActionError(null)
    try {
      if (method === 'card') {
        await confirmWithCard(
          id,
          form.get('number') as string,
          Number(form.get('exp_month')),
          Number(form.get('exp_year')),
          form.get('cvc') as string,
        )
      } else {
        await confirmWithUpi(id, form.get('vpa') as string)
      }
      await reload(id)
    } catch (error) {
      setActionError(error instanceof ApiError ? error.message : 'Could not confirm this payment.')
    } finally {
      setBusy(false)
    }
  }

  async function onCancel() {
    if (!id) return
    setBusy(true)
    setActionError(null)
    try {
      await cancelPayment(id)
      await reload(id)
    } catch (error) {
      setActionError(error instanceof ApiError ? error.message : 'Could not cancel this payment.')
    } finally {
      setBusy(false)
    }
  }

  async function onRefund(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!id) return
    const form = new FormData(event.currentTarget)
    const rupees = Number(form.get('amount'))
    const reason = (form.get('reason') as string) || undefined
    setRefunding(true)
    setRefundError(null)
    try {
      await createRefund(id, Math.round(rupees * 100), reason)
      await reload(id)
    } catch (error) {
      setRefundError(error instanceof ApiError ? error.message : 'Could not refund this payment.')
    } finally {
      setRefunding(false)
    }
  }

  return (
    <div>
      <div className={styles.pageHeader}>
        <h1 className={styles.pageTitle}>Payment</h1>
      </div>

      {load.phase === 'loading' && <div className={styles.skeleton} />}

      {load.phase === 'error' && (
        <p className={styles.statusLine} data-kind="error">
          {load.message}
        </p>
      )}

      {load.phase === 'ready' && (
        <div className={styles.layout}>
          <section className={styles.timeline}>
            <h2 className={styles.sectionTitle}>Attempts</h2>
            {load.payment.attempts && load.payment.attempts.length > 0 ? (
              <ul className={styles.attemptList}>
                {load.payment.attempts.map((attempt) => {
                  const risk = load.riskAssessments.find((a) => a.attempt_id === attempt.id)
                  return (
                    <li key={attempt.id} className={styles.attempt}>
                      <div className={styles.attemptHead}>
                        <StatusTag status={attempt.status} />
                        <span className={styles.mono}>{attempt.id}</span>
                        {risk && risk.outcome !== 'allow' && <StatusTag status={risk.outcome} />}
                      </div>
                      <div className={styles.attemptDetail}>
                        {attempt.method === 'card' && attempt.card && (
                          <span>
                            Card ({attempt.card.brand} •••• {attempt.card.last4})
                          </span>
                        )}
                        {attempt.method === 'upi' && attempt.upi && <span>UPI ({attempt.upi.vpa})</span>}
                        {attempt.failure_code && <span className={styles.failureCode}>{attempt.failure_code}</span>}
                        <span>{formatDate(attempt.created_at)}</span>
                        {risk && risk.matched_rules.length > 0 && (
                          <span>Risk: {risk.matched_rules.join(', ')}</span>
                        )}
                      </div>
                    </li>
                  )
                })}
              </ul>
            ) : (
              <p className={styles.empty}>No attempts yet.</p>
            )}

            {load.payment.status === 'requires_payment_method' && (
              <div className={styles.confirmPanel}>
                <h2 className={styles.sectionTitle}>Confirm with a test instrument</h2>
                {actionError && (
                  <p className={styles.statusLine} data-kind="error">
                    {actionError}
                  </p>
                )}
                <div className={styles.methodToggle}>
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
                <form onSubmit={(e) => void onConfirm(e)}>
                  {method === 'card' ? (
                    <>
                      <Field label="Card number" name="number" required defaultValue="4242424242424242" />
                      <Field label="Exp. month" name="exp_month" type="number" required defaultValue={12} />
                      <Field label="Exp. year" name="exp_year" type="number" required defaultValue={2099} />
                      <Field label="CVC" name="cvc" required defaultValue="123" />
                    </>
                  ) : (
                    <Field label="UPI VPA" name="vpa" required defaultValue="success@surepay" />
                  )}
                  <div className={styles.actions}>
                    <Button type="submit" busy={busy}>
                      {busy ? 'Confirming…' : `Pay ${formatMoney(load.payment.amount)}`}
                    </Button>
                    <Button type="button" variant="quiet" busy={busy} onClick={() => void onCancel()}>
                      Cancel payment
                    </Button>
                  </div>
                </form>
              </div>
            )}

            {load.payment.status === 'processing' && (
              <p className={styles.empty}>
                Processing — a UPI collect request is waiting to be resolved; this page refreshes when you reload.
              </p>
            )}

            <h2 className={styles.sectionTitle}>Refunds</h2>
            {load.refunds.length > 0 ? (
              <ul className={styles.attemptList}>
                {load.refunds.map((refund) => (
                  <li key={refund.id} className={styles.attempt}>
                    <div className={styles.attemptHead}>
                      <StatusTag status={refund.status} />
                      <span className={styles.mono}>{refund.id}</span>
                    </div>
                    <div className={styles.attemptDetail}>
                      <span>{formatMoney(refund.amount)}</span>
                      {refund.reason && <span>{refund.reason}</span>}
                      <span>{formatDate(refund.created_at)}</span>
                    </div>
                  </li>
                ))}
              </ul>
            ) : (
              <p className={styles.empty}>No refunds yet.</p>
            )}

            {load.payment.status === 'succeeded' && load.payment.amount - load.payment.amount_refunded > 0 && (
              <div className={styles.confirmPanel}>
                <h2 className={styles.sectionTitle}>Issue a refund</h2>
                {refundError && (
                  <p className={styles.statusLine} data-kind="error">
                    {refundError}
                  </p>
                )}
                <form onSubmit={(e) => void onRefund(e)}>
                  <Field
                    label="Amount (₹)"
                    name="amount"
                    type="number"
                    step="0.01"
                    min="0.01"
                    max={(load.payment.amount - load.payment.amount_refunded) / 100}
                    required
                    defaultValue={(load.payment.amount - load.payment.amount_refunded) / 100}
                  />
                  <Field label="Reason" name="reason" />
                  <div className={styles.actions}>
                    <Button type="submit" busy={refunding}>
                      {refunding ? 'Refunding…' : 'Refund'}
                    </Button>
                  </div>
                </form>
              </div>
            )}
          </section>

          <aside className={styles.facts}>
            <h2 className={styles.sectionTitle}>Details</h2>
            <dl className={styles.factList}>
              <div className={styles.fact}>
                <dt>ID</dt>
                <dd className={styles.mono}>{load.payment.id}</dd>
              </div>
              <div className={styles.fact}>
                <dt>Status</dt>
                <dd>
                  <StatusTag status={load.payment.status} />
                </dd>
              </div>
              <div className={styles.fact}>
                <dt>Amount</dt>
                <dd>{formatMoney(load.payment.amount)}</dd>
              </div>
              <div className={styles.fact}>
                <dt>Fee</dt>
                <dd>{formatMoney(load.payment.fee_amount)}</dd>
              </div>
              <div className={styles.fact}>
                <dt>Net</dt>
                <dd>{formatMoney(load.payment.net_amount)}</dd>
              </div>
              <div className={styles.fact}>
                <dt>Refunded</dt>
                <dd>{formatMoney(load.payment.amount_refunded)}</dd>
              </div>
              <div className={styles.fact}>
                <dt>Description</dt>
                <dd>{load.payment.description ?? '—'}</dd>
              </div>
              <div className={styles.fact}>
                <dt>Customer</dt>
                <dd>{load.payment.customer_email ?? '—'}</dd>
              </div>
              <div className={styles.fact}>
                <dt>Created</dt>
                <dd>{formatDate(load.payment.created_at)}</dd>
              </div>
            </dl>
          </aside>
        </div>
      )}
    </div>
  )
}
