export interface HealthStatus {
  status: string
}

/**
 * Calls the backend's real health endpoint through the /api proxy (dev
 * server) or nginx (Docker Compose). No mock data: a successful response
 * means PostgreSQL and Redis are both reachable, because Spring Boot
 * Actuator aggregates both indicators into this one status.
 */
export async function fetchHealth(signal?: AbortSignal): Promise<HealthStatus> {
  const response = await fetch('/api/actuator/health', { signal })
  if (!response.ok) {
    throw new Error(`Health check failed with status ${response.status}`)
  }
  return (await response.json()) as HealthStatus
}
