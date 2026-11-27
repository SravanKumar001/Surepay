import { useState, type FormEvent } from 'react'
import { useNavigate, Link } from 'react-router'
import { useAuth } from '../auth/AuthContext'
import { ApiError } from '../api/client'
import { AuthLayout } from '../components/AuthLayout'
import { Field } from '../components/Field'
import { Button } from '../components/Button'
import styles from '../components/AuthLayout.module.css'

export function LoginPage() {
  const { login } = useAuth()
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)

  async function onSubmit(event: FormEvent) {
    event.preventDefault()
    setFormError(null)
    setBusy(true)
    try {
      await login(email, password)
      void navigate('/app')
    } catch (error) {
      if (error instanceof ApiError && error.code === 'too_many_attempts') {
        setFormError('Too many attempts. Try again in a few minutes.')
      } else if (error instanceof ApiError && error.code === 'invalid_credentials') {
        setFormError('Incorrect email or password.')
      } else {
        setFormError('Something went wrong. Try again.')
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthLayout title="SurePay" subtitle="Sign in to your sandbox account.">
      <form className={styles.form} onSubmit={(e) => void onSubmit(e)}>
        {formError && <p className={styles.formError}>{formError}</p>}
        <Field
          label="Email"
          type="email"
          autoComplete="email"
          required
          value={email}
          onChange={(e) => setEmail(e.target.value)}
        />
        <Field
          label="Password"
          type="password"
          autoComplete="current-password"
          required
          value={password}
          onChange={(e) => setPassword(e.target.value)}
        />
        <div className={styles.actions}>
          <Button type="submit" busy={busy}>
            {busy ? 'Signing in…' : 'Sign in'}
          </Button>
          <span className={styles.switchLink}>
            No account? <Link to="/register">Register</Link>
          </span>
        </div>
      </form>
    </AuthLayout>
  )
}
