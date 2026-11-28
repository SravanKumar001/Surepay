import { Fragment, useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { createApiKey, listApiKeys, revokeApiKey, type ApiKey } from '../api/apiKeys'
import {
  createWebhookEndpoint,
  deleteWebhookEndpoint,
  getDelivery,
  listDeliveries,
  listEvents,
  listWebhookEndpoints,
  resendDelivery,
  rotateWebhookSecret,
  updateWebhookEndpoint,
  WEBHOOK_EVENT_TYPES,
  type WebhookDelivery,
  type WebhookEndpoint,
  type WebhookEvent,
} from '../api/webhooks'
import { ApiError } from '../api/client'
import { formatDate } from '../format'
import { Button } from '../components/Button'
import { Field } from '../components/Field'
import { StatusTag } from '../components/StatusTag'
import styles from './DeveloperConsolePage.module.css'

type Load =
  | { phase: 'loading' }
  | { phase: 'error'; message: string }
  | {
      phase: 'ready'
      apiKeys: ApiKey[]
      endpoints: WebhookEndpoint[]
      events: WebhookEvent[]
      deliveries: WebhookDelivery[]
    }

export function DeveloperConsolePage() {
  const [load, setLoad] = useState<Load>({ phase: 'loading' })
  const [revealedSecret, setRevealedSecret] = useState<{ label: string; secret: string } | null>(null)
  const [expandedDelivery, setExpandedDelivery] = useState<WebhookDelivery | null>(null)
  const [keyError, setKeyError] = useState<string | null>(null)
  const [endpointError, setEndpointError] = useState<string | null>(null)

  function reload() {
    return Promise.all([listApiKeys(), listWebhookEndpoints(), listEvents(), listDeliveries()]).then(
      ([keys, endpoints, events, deliveries]) =>
        setLoad({
          phase: 'ready',
          apiKeys: keys.data,
          endpoints: endpoints.data,
          events: events.data,
          deliveries: deliveries.data,
        }),
    )
  }

  useEffect(() => {
    reload().catch(() => setLoad({ phase: 'error', message: 'Could not load the developer console.' }))
  }, [])

  async function onCreateKey(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const data = new FormData(form)
    setKeyError(null)
    try {
      const key = await createApiKey(data.get('name') as string)
      setRevealedSecret({ label: 'API key', secret: key.secret ?? '' })
      form.reset()
      await reload()
    } catch (error) {
      setKeyError(error instanceof ApiError ? error.message : 'Could not create this key.')
    }
  }

  async function onRevokeKey(id: string) {
    await revokeApiKey(id)
    await reload()
  }

  async function onCreateEndpoint(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const data = new FormData(form)
    const url = data.get('url') as string
    const enabledEvents = WEBHOOK_EVENT_TYPES.filter((type) => data.get(type) === 'on')
    setEndpointError(null)
    try {
      const endpoint = await createWebhookEndpoint(url, enabledEvents)
      setRevealedSecret({ label: 'Webhook signing secret', secret: endpoint.secret ?? '' })
      form.reset()
      await reload()
    } catch (error) {
      setEndpointError(error instanceof ApiError ? error.message : 'Could not add this endpoint.')
    }
  }

  async function onToggleEndpoint(endpoint: WebhookEndpoint) {
    await updateWebhookEndpoint(endpoint.id, endpoint.url, endpoint.enabled_events, !endpoint.enabled)
    await reload()
  }

  async function onRotateSecret(id: string) {
    const rotated = await rotateWebhookSecret(id)
    setRevealedSecret({ label: 'Webhook signing secret', secret: rotated.secret ?? '' })
  }

  async function onDeleteEndpoint(id: string) {
    await deleteWebhookEndpoint(id)
    await reload()
  }

  async function onExpandDelivery(id: string) {
    setExpandedDelivery(await getDelivery(id))
  }

  async function onResend(id: string) {
    await resendDelivery(id)
    await reload()
    if (expandedDelivery?.id === id) {
      await onExpandDelivery(id)
    }
  }

  return (
    <div>
      <div className={styles.pageHeader}>
        <h1 className={styles.pageTitle}>Developers</h1>
      </div>

      {load.phase === 'loading' && <div className={styles.skeleton} />}
      {load.phase === 'error' && (
        <p className={styles.statusLine} data-kind="error">
          {load.message}
        </p>
      )}

      {revealedSecret && (
        <div className={styles.secretReveal}>
          <p className={styles.secretLabel}>{revealedSecret.label} — shown once, now:</p>
          <div className={styles.secretRow}>
            <span className={styles.mono}>{revealedSecret.secret}</span>
            <Button
              variant="secondary"
              onClick={() => void navigator.clipboard?.writeText(revealedSecret.secret)}
            >
              Copy
            </Button>
          </div>
          <p className={styles.secretWarning}>
            This will not be shown again. Store it somewhere safe.
          </p>
          <Button variant="quiet" onClick={() => setRevealedSecret(null)}>
            Done
          </Button>
        </div>
      )}

      {load.phase === 'ready' && (
        <>
          <section className={styles.section}>
            <h2 className={styles.sectionTitle}>API keys</h2>
            {keyError && (
              <p className={styles.statusLine} data-kind="error">
                {keyError}
              </p>
            )}
            <form className={styles.addForm} onSubmit={(e) => void onCreateKey(e)}>
              <Field label="Key name" name="name" required placeholder="Backend integration" />
              <Button type="submit">Create key</Button>
            </form>
            {load.apiKeys.length === 0 ? (
              <p className={styles.empty}>No API keys yet.</p>
            ) : (
              <table className={styles.table}>
                <thead>
                  <tr>
                    <th>Name</th>
                    <th>Key</th>
                    <th>Last used</th>
                    <th>Created</th>
                    <th />
                  </tr>
                </thead>
                <tbody>
                  {load.apiKeys.map((key) => (
                    <tr key={key.id}>
                      <td>{key.name}</td>
                      <td className={styles.mono}>
                        {key.prefix}…{key.last4}
                      </td>
                      <td>{key.last_used_at ? formatDate(key.last_used_at) : 'Never'}</td>
                      <td>{formatDate(key.created_at)}</td>
                      <td>
                        <Button variant="quiet" onClick={() => void onRevokeKey(key.id)}>
                          Revoke
                        </Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>

          <section className={styles.section}>
            <h2 className={styles.sectionTitle}>Webhook endpoints</h2>
            {endpointError && (
              <p className={styles.statusLine} data-kind="error">
                {endpointError}
              </p>
            )}
            <form className={styles.addForm} onSubmit={(e) => void onCreateEndpoint(e)}>
              <Field label="Endpoint URL" name="url" type="url" required placeholder="https://example.com/webhook" />
              <fieldset className={styles.eventFieldset}>
                <legend className={styles.selectLabel}>Events</legend>
                {WEBHOOK_EVENT_TYPES.map((type) => (
                  <label key={type} className={styles.checkboxLabel}>
                    <input type="checkbox" name={type} />
                    {type}
                  </label>
                ))}
              </fieldset>
              <Button type="submit">Add endpoint</Button>
            </form>
            {load.endpoints.length === 0 ? (
              <p className={styles.empty}>No webhook endpoints yet.</p>
            ) : (
              <table className={styles.table}>
                <thead>
                  <tr>
                    <th>URL</th>
                    <th>Events</th>
                    <th>Status</th>
                    <th />
                  </tr>
                </thead>
                <tbody>
                  {load.endpoints.map((endpoint) => (
                    <tr key={endpoint.id}>
                      <td className={styles.mono}>{endpoint.url}</td>
                      <td>{endpoint.enabled_events.join(', ')}</td>
                      <td>{endpoint.enabled ? 'Enabled' : 'Disabled'}</td>
                      <td className={styles.rowActions}>
                        <Button variant="quiet" onClick={() => void onToggleEndpoint(endpoint)}>
                          {endpoint.enabled ? 'Disable' : 'Enable'}
                        </Button>
                        <Button variant="quiet" onClick={() => void onRotateSecret(endpoint.id)}>
                          Rotate secret
                        </Button>
                        <Button variant="quiet" onClick={() => void onDeleteEndpoint(endpoint.id)}>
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
            <h2 className={styles.sectionTitle}>Deliveries</h2>
            {load.deliveries.length === 0 ? (
              <p className={styles.empty}>No deliveries yet. They appear once an event fires.</p>
            ) : (
              <table className={styles.table}>
                <thead>
                  <tr>
                    <th>Delivery</th>
                    <th>Event</th>
                    <th>Status</th>
                    <th>Attempts</th>
                    <th>Next attempt</th>
                    <th />
                  </tr>
                </thead>
                <tbody>
                  {load.deliveries.map((delivery) => (
                    <Fragment key={delivery.id}>
                      <tr className={styles.row}>
                        <td className={styles.mono}>
                          <button
                            type="button"
                            className={styles.rowExpandButton}
                            aria-expanded={expandedDelivery?.id === delivery.id}
                            onClick={() => void onExpandDelivery(delivery.id)}
                          >
                            {delivery.id}
                          </button>
                        </td>
                        <td className={styles.mono}>{delivery.event_id}</td>
                        <td>
                          <StatusTag status={delivery.status} />
                        </td>
                        <td>{delivery.attempt_count}</td>
                        <td>{delivery.next_attempt_at ? formatDate(delivery.next_attempt_at) : '—'}</td>
                        <td>
                          {delivery.status === 'failed' && (
                            <Button
                              variant="quiet"
                              onClick={(e) => {
                                e.stopPropagation()
                                void onResend(delivery.id)
                              }}
                            >
                              Resend
                            </Button>
                          )}
                        </td>
                      </tr>
                      {expandedDelivery?.id === delivery.id && (
                        <tr>
                          <td colSpan={6}>
                            <ul className={styles.attemptList}>
                              {(expandedDelivery.attempts ?? []).map((attempt, i) => (
                                <li key={i}>
                                  {attempt.response_status ?? 'no response'} — {attempt.error ?? 'ok'} (
                                  {attempt.duration_ms} ms) at {formatDate(attempt.created_at)}
                                </li>
                              ))}
                              {(expandedDelivery.attempts ?? []).length === 0 && (
                                <li className={styles.empty}>No attempts yet.</li>
                              )}
                            </ul>
                          </td>
                        </tr>
                      )}
                    </Fragment>
                  ))}
                </tbody>
              </table>
            )}
          </section>

          <section className={styles.section}>
            <h2 className={styles.sectionTitle}>Events</h2>
            {load.events.length === 0 ? (
              <p className={styles.empty}>No events yet.</p>
            ) : (
              <table className={styles.table}>
                <thead>
                  <tr>
                    <th>Event</th>
                    <th>Type</th>
                    <th>Payment</th>
                    <th>Created</th>
                  </tr>
                </thead>
                <tbody>
                  {load.events.map((event) => (
                    <tr key={event.id}>
                      <td className={styles.mono}>{event.id}</td>
                      <td>{event.type}</td>
                      <td className={styles.mono}>
                        <Link to={`/app/payments/${event.payment_id}`}>{event.payment_id}</Link>
                      </td>
                      <td>{formatDate(event.created_at)}</td>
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
