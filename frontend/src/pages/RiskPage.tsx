import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import {
  addBlocklistEmail,
  addBlocklistInstrument,
  deleteBlocklistEntry,
  listBlocklist,
  listRiskAssessments,
  listRiskRules,
  reviewAssessment,
  updateRiskRule,
  type BlocklistEntry,
  type RiskAssessment,
  type RiskRule,
  type RuleAction,
} from '../api/risk'
import { ApiError } from '../api/client'
import { formatDate } from '../format'
import { Button } from '../components/Button'
import { Field } from '../components/Field'
import { StatusTag } from '../components/StatusTag'
import styles from './RiskPage.module.css'

type Load =
  | { phase: 'loading' }
  | { phase: 'error'; message: string }
  | { phase: 'ready'; rules: RiskRule[]; blocklist: BlocklistEntry[]; assessments: RiskAssessment[] }

const RULE_LABELS: Record<string, string> = {
  amount_threshold: 'Amount above threshold',
  attempt_velocity: 'Attempts on one instrument',
  decline_velocity: 'Declines on one instrument',
  blocklist: 'Blocklist (customer email or instrument)',
}

export function RiskPage() {
  const [load, setLoad] = useState<Load>({ phase: 'loading' })
  const [reviewFilter, setReviewFilter] = useState('open')
  const [blocklistError, setBlocklistError] = useState<string | null>(null)
  const [addingBlocklist, setAddingBlocklist] = useState(false)

  function reload() {
    return Promise.all([listRiskRules(), listBlocklist(), listRiskAssessments({ reviewStatus: 'open' })]).then(
      ([rules, blocklist, assessments]) => setLoad({ phase: 'ready', rules, blocklist, assessments: assessments.data }),
    )
  }

  useEffect(() => {
    reload().catch(() => setLoad({ phase: 'error', message: 'Could not load risk settings.' }))
  }, [])

  async function onReviewFilterChange(next: string) {
    setReviewFilter(next)
    if (load.phase !== 'ready') return
    const page = await listRiskAssessments(next === 'all' ? {} : { reviewStatus: next })
    setLoad({ ...load, assessments: page.data })
  }

  async function onAddEmail(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const email = (form.get('email') as string).trim()
    setAddingBlocklist(true)
    setBlocklistError(null)
    try {
      await addBlocklistEmail(email)
      await reload()
      event.currentTarget.reset()
    } catch (error) {
      setBlocklistError(error instanceof ApiError ? error.message : 'Could not add this entry.')
    } finally {
      setAddingBlocklist(false)
    }
  }

  async function onAddInstrument(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const attemptId = (form.get('attempt_id') as string).trim()
    setAddingBlocklist(true)
    setBlocklistError(null)
    try {
      await addBlocklistInstrument(attemptId)
      await reload()
      event.currentTarget.reset()
    } catch (error) {
      setBlocklistError(error instanceof ApiError ? error.message : 'Could not add this entry.')
    } finally {
      setAddingBlocklist(false)
    }
  }

  async function onDeleteBlocklist(id: string) {
    await deleteBlocklistEntry(id)
    await reload()
  }

  async function onReview(id: string, status: 'safe' | 'fraud') {
    await reviewAssessment(id, status)
    await onReviewFilterChange(reviewFilter)
  }

  async function onQuickBlockInstrument(attemptId: string) {
    await addBlocklistInstrument(attemptId)
    await reload()
  }

  return (
    <div>
      <div className={styles.pageHeader}>
        <h1 className={styles.pageTitle}>Risk</h1>
      </div>

      {load.phase === 'loading' && <div className={styles.skeleton} />}
      {load.phase === 'error' && (
        <p className={styles.statusLine} data-kind="error">
          {load.message}
        </p>
      )}

      {load.phase === 'ready' && (
        <>
          <section className={styles.section}>
            <h2 className={styles.sectionTitle}>Rules</h2>
            <div className={styles.rules}>
              {load.rules.map((rule) => (
                <RuleRow key={rule.type} rule={rule} onSaved={() => void reload()} />
              ))}
            </div>
          </section>

          <section className={styles.section}>
            <h2 className={styles.sectionTitle}>Blocklist</h2>
            <form className={styles.addForm} onSubmit={(e) => void onAddEmail(e)}>
              {blocklistError && (
                <p className={styles.statusLine} data-kind="error">
                  {blocklistError}
                </p>
              )}
              <Field label="Block a customer email" name="email" type="email" required placeholder="name@example.com" />
              <Button type="submit" busy={addingBlocklist}>
                {addingBlocklist ? 'Adding…' : 'Add'}
              </Button>
            </form>
            <form className={styles.addForm} onSubmit={(e) => void onAddInstrument(e)}>
              <Field
                label="Block an instrument by attempt ID"
                name="attempt_id"
                required
                placeholder="att_…"
              />
              <Button type="submit" variant="secondary" busy={addingBlocklist}>
                {addingBlocklist ? 'Adding…' : 'Add'}
              </Button>
            </form>
            {load.blocklist.length === 0 ? (
              <p className={styles.empty}>Nothing blocked yet.</p>
            ) : (
              <table className={styles.table}>
                <thead>
                  <tr>
                    <th>Kind</th>
                    <th>Value</th>
                    <th>Added</th>
                    <th />
                  </tr>
                </thead>
                <tbody>
                  {load.blocklist.map((entry) => (
                    <tr key={entry.id}>
                      <td>{entry.kind}</td>
                      <td className={styles.mono}>{entry.value}</td>
                      <td>{formatDate(entry.created_at)}</td>
                      <td>
                        <Button variant="quiet" onClick={() => void onDeleteBlocklist(entry.id)}>
                          Remove
                        </Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>

          <section className={styles.section}>
            <h2 className={styles.sectionTitle}>Review</h2>
            <label className={styles.selectField}>
              <span className={styles.selectLabel}>Status</span>
              <select value={reviewFilter} onChange={(e) => void onReviewFilterChange(e.target.value)}>
                <option value="open">Needs review</option>
                <option value="safe">Marked safe</option>
                <option value="fraud">Marked fraudulent</option>
                <option value="all">All assessments</option>
              </select>
            </label>
            {load.assessments.length === 0 ? (
              <p className={styles.empty}>Nothing to review.</p>
            ) : (
              <table className={styles.table}>
                <thead>
                  <tr>
                    <th>Payment</th>
                    <th>Outcome</th>
                    <th>Matched rules</th>
                    <th>Created</th>
                    <th>Status</th>
                    <th />
                  </tr>
                </thead>
                <tbody>
                  {load.assessments.map((a) => (
                    <tr key={a.id}>
                      <td className={styles.mono}>
                        <Link to={`/app/payments/${a.payment_id}`}>{a.payment_id}</Link>
                      </td>
                      <td>
                        <StatusTag status={a.outcome} />
                      </td>
                      <td>{a.matched_rules.join(', ') || '—'}</td>
                      <td>{formatDate(a.created_at)}</td>
                      <td>{a.review_status ?? '—'}</td>
                      <td>
                        <div className={styles.reviewActions}>
                          {a.review_status === 'open' && (
                            <>
                              <Button variant="secondary" onClick={() => void onReview(a.id, 'safe')}>
                                Mark safe
                              </Button>
                              <Button variant="quiet" onClick={() => void onReview(a.id, 'fraud')}>
                                Mark fraudulent
                              </Button>
                            </>
                          )}
                          <Button variant="quiet" onClick={() => void onQuickBlockInstrument(a.attempt_id)}>
                            Block instrument
                          </Button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>
        </>
      )}
    </div>
  )
}

function RuleRow({ rule, onSaved }: { rule: RiskRule; onSaved: () => void }) {
  const [enabled, setEnabled] = useState(rule.enabled)
  const [action, setAction] = useState<RuleAction>(rule.action)
  const [thresholdAmount, setThresholdAmount] = useState(
    rule.threshold_amount != null ? rule.threshold_amount / 100 : '',
  )
  const [thresholdCount, setThresholdCount] = useState(rule.threshold_count ?? '')
  const [windowSeconds, setWindowSeconds] = useState(rule.window_seconds ?? '')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function onSave() {
    setBusy(true)
    setError(null)
    try {
      await updateRiskRule(
        rule.type,
        enabled,
        action,
        thresholdAmount === '' ? null : Math.round(Number(thresholdAmount) * 100),
        thresholdCount === '' ? null : Number(thresholdCount),
        windowSeconds === '' ? null : Number(windowSeconds),
      )
      onSaved()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save this rule.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className={styles.rule}>
      <div className={styles.ruleHead}>
        <label className={styles.enabledToggle}>
          <input type="checkbox" checked={enabled} onChange={(e) => setEnabled(e.target.checked)} />
          {RULE_LABELS[rule.type] ?? rule.type}
        </label>
        <label className={styles.selectField}>
          <span className={styles.selectLabel}>Action</span>
          <select value={action} onChange={(e) => setAction(e.target.value as RuleAction)}>
            <option value="flag">Flag</option>
            <option value="block">Block</option>
          </select>
        </label>
      </div>
      {error && (
        <p className={styles.statusLine} data-kind="error">
          {error}
        </p>
      )}
      <div className={styles.ruleFields}>
        {rule.type === 'amount_threshold' && (
          <Field
            label="Threshold amount (₹)"
            type="number"
            step="0.01"
            min="0"
            value={thresholdAmount}
            onChange={(e) => setThresholdAmount(e.target.value === '' ? '' : Number(e.target.value))}
          />
        )}
        {(rule.type === 'attempt_velocity' || rule.type === 'decline_velocity') && (
          <>
            <Field
              label="Count"
              type="number"
              min="1"
              value={thresholdCount}
              onChange={(e) => setThresholdCount(e.target.value === '' ? '' : Number(e.target.value))}
            />
            <Field
              label="Window (seconds)"
              type="number"
              min="1"
              value={windowSeconds}
              onChange={(e) => setWindowSeconds(e.target.value === '' ? '' : Number(e.target.value))}
            />
          </>
        )}
      </div>
      <Button variant="secondary" busy={busy} onClick={() => void onSave()}>
        {busy ? 'Saving…' : 'Save'}
      </Button>
    </div>
  )
}
