import styles from './StatusTag.module.css'

const LABELS: Record<string, string> = {
  requires_payment_method: 'Awaiting payment method',
  processing: 'Processing',
  succeeded: 'Succeeded',
  canceled: 'Canceled',
  failed: 'Failed',
  allow: 'Allowed',
  flag: 'Flagged',
  block: 'Blocked',
}

const TONES: Record<string, 'success' | 'warning' | 'danger' | 'neutral'> = {
  requires_payment_method: 'neutral',
  processing: 'warning',
  succeeded: 'success',
  canceled: 'neutral',
  failed: 'danger',
  allow: 'success',
  flag: 'warning',
  block: 'danger',
}

export function StatusTag({ status }: { status: string }) {
  const tone = TONES[status] ?? 'neutral'
  return (
    <span className={`${styles.status} ${styles[tone]}`}>
      <span className={styles.mark} aria-hidden="true" />
      {LABELS[status] ?? status}
    </span>
  )
}
