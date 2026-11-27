/** The fixed error shape from docs/ARCHITECTURE.md section 7. */
export interface ApiErrorBody {
  type: string
  code: string
  message: string
  param: string | null
  request_id: string | null
}

export class ApiError extends Error {
  readonly code: string
  readonly param: string | null
  readonly status: number

  constructor(status: number, body: ApiErrorBody) {
    super(body.message)
    this.status = status
    this.code = body.code
    this.param = body.param
  }
}

function readCookie(name: string): string | null {
  const match = document.cookie.match(new RegExp(`(?:^|; )${name}=([^;]*)`))
  return match ? decodeURIComponent(match[1]) : null
}

const UNSAFE_METHODS = new Set(['POST', 'PUT', 'PATCH', 'DELETE'])

/**
 * Calls the backend through the /api proxy (Vite dev server or nginx).
 * Cookies carry the session; unsafe methods get the CSRF header from the
 * non-HttpOnly sp_csrf cookie (double-submit, see docs/ARCHITECTURE.md
 * section 6).
 */
export async function api<T>(
  method: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE',
  path: string,
  body?: unknown,
  extraHeaders?: Record<string, string>,
): Promise<T> {
  const headers: Record<string, string> = { ...extraHeaders }
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  if (UNSAFE_METHODS.has(method)) {
    const csrf = readCookie('sp_csrf')
    if (csrf) {
      headers['X-CSRF-Token'] = csrf
    }
  }

  const response = await fetch(`/api${path}`, {
    method,
    headers,
    credentials: 'include',
    body: body === undefined ? undefined : JSON.stringify(body),
  })

  if (response.status === 204) {
    return undefined as T
  }

  const text = await response.text()
  const data = text ? (JSON.parse(text) as unknown) : undefined

  if (!response.ok) {
    const errorBody = (data as { error?: ApiErrorBody } | undefined)?.error
    throw new ApiError(
      response.status,
      errorBody ?? { type: 'api_error', code: 'unknown_error', message: 'Something went wrong', param: null, request_id: null },
    )
  }

  return data as T
}
