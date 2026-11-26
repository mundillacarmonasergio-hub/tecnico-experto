export type IncidentStatus = 'ABIERTA' | 'EN_CURSO' | 'CERRADA'
export type Incident = {
  id: string
  machineUid: string
  symptomText: string
  status: IncidentStatus
  openedAt: string
  closedAt: string | null
  productionConfirmedAt?: string | null
  productionConfirmedBy?: string | null
  productionConfirmationNote?: string | null
  closureReason?: 'INACTIVIDAD' | 'SIN_PARTICIPANTES' | 'RESUELTA' | null
}
export type IncidentMessage = {
  id: string
  role: 'USER' | 'ASSISTANT' | 'SYSTEM'
  content: string
  createdAt: string
  authorId: string | null
  authorDisplayName: string | null
}
export type Participant = {
  id: string
  userId: string
  displayName: string | null
  joinedAt: string
  lastConfirmationAt: string | null
  own: boolean
}
export type Page<T> = {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export class IncidentApiError extends Error {
  readonly status: number
  constructor(status: number, message: string) {
    super(message)
    this.status = status
    this.name = 'IncidentApiError'
  }
}

export async function incidentRequest<T>(
  path: string,
  token: string,
  renew: () => Promise<string | null>,
  method: 'GET' | 'POST' | 'PATCH' = 'GET',
  body?: object,
): Promise<T> {
  const send = (access: string) => fetch(path, {
    method,
    headers: {
      Authorization: `Bearer ${access}`,
      ...(body ? { 'Content-Type': 'application/json' } : {}),
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
    credentials: 'same-origin',
    cache: 'no-store',
  })

  let response = await send(token)
  if (response.status === 401) {
    const updated = await renew()
    if (!updated) throw new IncidentApiError(401, 'La sesión ha caducado.')
    response = await send(updated)
  }
  if (!response.ok) {
    let detail: string | undefined
    try {
      const raw: unknown = await response.json()
      if (raw && typeof raw === 'object' && 'detail' in raw && typeof raw.detail === 'string') {
        detail = raw.detail
      }
    } catch { /* respuesta sin JSON */ }
    throw new IncidentApiError(response.status, detail ?? `Error HTTP ${response.status}`)
  }
  // Los endpoints sin contenido deben invocarse con T incluyendo undefined.
  if (response.status === 204) return undefined as T
  return response.json() as Promise<T>
}
