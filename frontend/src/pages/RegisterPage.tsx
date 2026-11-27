import { useState, type FormEvent } from 'react'
import { useNavigate, Link } from 'react-router'
import { useAuth } from '../auth/AuthContext'
import { ApiError } from '../api/client'
import { AuthLayout } from '../components/AuthLayout'
import { Field } from '../components/Field'
import { Button } from '../components/Button'
import styles from '../components/AuthLayout.module.css'

export function RegisterPage() {
  const { register } = useAuth()
  const navigate = useNavigate()
  const [businessName, setBusinessName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)
  const [emailError, setEmailError] = useState<string | null>(null)
  const [passwordError, setPasswordError] = useState<string | null>(null)

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setFormError(null)
    setEmailError(null)
    setPasswordError(null)
    setBusy(true)
    try {
      await register(businessName, email, password)
      void navigate('/app')
    } catch (error) {
      if (error instanceof ApiError && error.code === 'email_already_registered') {
        setEmailError('An account with this email already exists.')
      } else if (error instanceof ApiError && error.param === 'password') {
        setPasswordError(error.message)
      } else if (error instanceof ApiError && error.code === 'too_many_attempts') {
        setFormError('Too many attempts. Try again in a while.')
      } else {
        setFormError('Something went wrong. Try again.')
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthLayout title="SurePay" subtitle="Create your sandbox account.">
      <form className={styles.form} onSubmit={(e) => void onSubmit(e)}>
        {formError && <p className={styles.formError}>{formError}</p>}
        <Field
          label="Business name"
          autoComplete="organization"
          required
          value={businessName}
          onChange={(e) => setBusinessName(e.target.value)}
        />
        <Field
          label="Email"
          type="email"
          autoComplete="email"
          required
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          error={emailError ?? undefined}
        />
        <Field
          label="Password"
          type="password"
          autoComplete="new-password"
          required
          minLength={12}
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          error={passwordError ?? undefined}
        />
        <div className={styles.actions}>
          <Button type="submit" busy={busy}>
            {busy ? 'Creating account…' : 'Create account'}
          </Button>
          <span className={styles.switchLink}>
            Have an account? <Link to="/login">Sign in</Link>
          </span>
        </div>
      </form>
    </AuthLayout>
  )
}
