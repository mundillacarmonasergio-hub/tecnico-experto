/**
 * Cliente de autenticación del navegador. El refresh token se guarda únicamente
 * en una cookie HttpOnly configurada por Spring Boot. Nunca se devuelve a JS.
 */
export type Session = {
  accessToken: string
  expiresIn: number
}

const AUTH_BASE = '/api/auth/browser'

/**
 * Una cookie HttpOnly se comparte entre todas las pestañas del mismo origen.
 * Serializamos login/refresh/logout para que nunca roten esa cookie a la vez.
 * Los Web Locks no guardan tokens en localStorage ni los exponen a JavaScript.
 */
function withCookieLock<T>(action: () => Promise<T>): Promise<T> {
  if (typeof navigator === 'undefined' || !navigator.locks?.request) {
    return Promise.reject(
      new Error('Este navegador no admite la coordinación segura entre pestañas. Actualízalo.'),
    )
  }
  return navigator.locks.request(
    'tecnico-experto-auth-cookie',
    { mode: 'exclusive' },
    action,
  )
}

function isSession(value: unknown): value is Session {
  if (value === null || typeof value !== 'object') return false
  const data = value as Record<string, unknown>
  return (
    typeof data.accessToken === 'string' &&
    data.accessToken.length > 0 &&
    typeof data.expiresIn === 'number' &&
    Number.isFinite(data.expiresIn) &&
    data.expiresIn > 0
  )
}

async function csrfToken(): Promise<string> {
  const response = await fetch(`${AUTH_BASE}/csrf`, {
    credentials: 'same-origin',
    cache: 'no-store',
  })
  if (!response.ok) {
    throw new Error(`No se pudo obtener la protección CSRF (HTTP ${response.status}).`)
  }

  const json: unknown = await response.json()
  if (
    json === null ||
    typeof json !== 'object' ||
    !('token' in json) ||
    typeof json.token !== 'string' ||
    !json.token
  ) {
    throw new Error('Respuesta CSRF no válida.')
  }
  return json.token
}

async function postWithCsrf(path: string, payload?: Record<string, string>) {
  const token = await csrfToken()
  return fetch(`${AUTH_BASE}${path}`, {
    method: 'POST',
    credentials: 'same-origin',
    cache: 'no-store',
    headers: {
      'Content-Type': 'application/json',
      'X-XSRF-TOKEN': token,
    },
    body: JSON.stringify(payload ?? {}),
  })
}

function authError(status: number): Error {
  if (status === 429) return new Error('Demasiados intentos. Inténtalo más tarde.')
  if (status === 401) return new Error('Credenciales o sesión no válidas.')
  if (status === 403) return new Error('La solicitud no superó la protección de seguridad (CSRF).')
  return new Error(`La autenticación ha fallado (HTTP ${status}).`)
}

async function sessionFrom(response: Response): Promise<Session> {
  if (!response.ok) throw authError(response.status)
  const data: unknown = await response.json()
  if (!isSession(data)) throw new Error('Respuesta de autenticación no válida.')
  return data
}

export async function login(username: string, password: string, otp?: string): Promise<Session> {
  return withCookieLock(async () =>
    sessionFrom(await postWithCsrf('/login', { username, password, ...(otp ? { otp } : {}) })),
  )
}

// Compartir la petición evita usar dos veces un refresh token durante los
// dobles montajes de React StrictMode y otras llamadas simultáneas de esta pestaña.
let refreshInFlight: Promise<Session> | null = null

export function refreshSession(): Promise<Session> {
  if (refreshInFlight) return refreshInFlight
  const request = withCookieLock(async () => sessionFrom(await postWithCsrf('/refresh')))
  refreshInFlight = request
  void request.then(
    () => { if (refreshInFlight === request) refreshInFlight = null },
    () => { if (refreshInFlight === request) refreshInFlight = null },
  )
  return request
}

export function logoutSession(): Promise<void> {
  return withCookieLock(async () => {
    const response = await postWithCsrf('/logout')
    if (!response.ok) throw authError(response.status)
  })
}
