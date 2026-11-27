import { useEffect, useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { useAuth } from '../auth/AuthContext'
import { getMerchantProfile, updateMerchantProfile, type MerchantProfile } from '../api/auth'
import { ApiError } from '../api/client'
import { Button } from '../components/Button'
import { Field } from '../components/Field'
import styles from './AppHome.module.css'

type Load = { phase: 'loading' } | { phase: 'error'; message: string } | { phase: 'ready'; profile: MerchantProfile }

const bpsToPercent = (bps: number) => (bps / 100).toFixed(2)
const percentToBps = (percent: string) => Math.round(Number(percent) * 100)

export function AppHome() {
  const { state, logout } = useAuth()
  const navigate = useNavigate()
  const [load, setLoad] = useState<Load>({ phase: 'loading' })
  const [editing, setEditing] = useState(false)
  const [saveError, setSaveError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    getMerchantProfile()
      .then((profile) => setLoad({ phase: 'ready', profile }))
      .catch(() => setLoad({ phase: 'error', message: 'Could not load your business profile.' }))
  }, [])

  async function onLogout() {
    await logout()
    void navigate('/login')
  }

  async function onSave(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    setSaving(true)
    setSaveError(null)
    try {
      const profile = await updateMerchantProfile(
        form.get('name') as string,
        percentToBps(form.get('cardFee') as string),
        percentToBps(form.get('upiFee') as string),
      )
      setLoad({ phase: 'ready', profile })
      setEditing(false)
    } catch (error) {
      setSaveError(error instanceof ApiError ? error.message : 'Could not save changes.')
    } finally {
      setSaving(false)
    }
  }

  const email = state.status === 'authenticated' ? state.user.email : ''

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <div className={styles.brand}>
          <span className={styles.wordmark}>SurePay</span>
          <span className={styles.sandbox}>Sandbox</span>
        </div>
        <div className={styles.identity}>
          {load.phase === 'ready' && <span className={styles.merchantName}>{load.profile.name}</span>}
          <Button variant="secondary" onClick={() => void onLogout()}>
            Log out
          </Button>
        </div>
      </header>

      <main className={styles.content}>
        <section className={styles.panel}>
          <h1 className={styles.panelTitle}>Business profile</h1>

          {load.phase === 'loading' && (
            <div className={styles.loadingRow}>
              <div className={styles.skeleton} />
            </div>
          )}

          {load.phase === 'error' && <p className={styles.statusLine} data-kind="error">{load.message}</p>}

          {load.phase === 'ready' && !editing && (
            <>
              <div className={styles.row}>
                <span className={styles.rowLabel}>Business name</span>
                <span className={styles.rowValue}>{load.profile.name}</span>
              </div>
              <div className={styles.row}>
                <span className={styles.rowLabel}>Email</span>
                <span className={styles.rowValue}>{email}</span>
              </div>
              <div className={styles.row}>
                <span className={styles.rowLabel}>Card fee</span>
                <span className={styles.rowValue}>{bpsToPercent(load.profile.card_fee_bps)}%</span>
              </div>
              <div className={styles.row}>
                <span className={styles.rowLabel}>UPI fee</span>
                <span className={styles.rowValue}>{bpsToPercent(load.profile.upi_fee_bps)}%</span>
              </div>
              <div className={styles.editActions}>
                <Button variant="secondary" onClick={() => setEditing(true)}>
                  Edit
                </Button>
              </div>
            </>
          )}

          {load.phase === 'ready' && editing && (
            <form onSubmit={(e) => void onSave(e)}>
              {saveError && <p className={styles.statusLine} data-kind="error">{saveError}</p>}
              <Field label="Business name" name="name" required defaultValue={load.profile.name} />
              <Field
                label="Card fee (%)"
                name="cardFee"
                type="number"
                step="0.01"
                min={0}
                max={100}
                required
                defaultValue={bpsToPercent(load.profile.card_fee_bps)}
              />
              <Field
                label="UPI fee (%)"
                name="upiFee"
                type="number"
                step="0.01"
                min={0}
                max={100}
                required
                defaultValue={bpsToPercent(load.profile.upi_fee_bps)}
              />
              <div className={styles.editActions}>
                <Button type="submit" busy={saving}>
                  {saving ? 'Saving…' : 'Save'}
                </Button>
                <Button type="button" variant="quiet" onClick={() => setEditing(false)}>
                  Cancel
                </Button>
              </div>
            </form>
          )}
        </section>
      </main>
    </div>
  )
}
