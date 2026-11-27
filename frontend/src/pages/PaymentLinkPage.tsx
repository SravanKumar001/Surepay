import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router'
import { createSessionFromLink, getPaymentLink } from '../api/checkout'
import styles from './PaymentLinkPage.module.css'

type Load = { phase: 'loading' } | { phase: 'error'; message: string }

export function PaymentLinkPage() {
  const { slug } = useParams<{ slug: string }>()
  const navigate = useNavigate()
  const [load, setLoad] = useState<Load>({ phase: 'loading' })

  useEffect(() => {
    if (!slug) return
    let active = true
    getPaymentLink(slug)
      .then(() => createSessionFromLink(slug))
      .then((session) => {
        if (active) void navigate(`/pay/${session.id}`, { replace: true })
      })
      .catch(() => {
        if (active) setLoad({ phase: 'error', message: 'This payment link is not available.' })
      })
    return () => {
      active = false
    }
  }, [slug, navigate])

  return (
    <div className={styles.shell}>
      {load.phase === 'loading' && <p>Starting your payment…</p>}
      {load.phase === 'error' && <p className={styles.error}>{load.message}</p>}
    </div>
  )
}
