/** API de consulta de máquinas. Los datos proceden de Spring Boot; no son de prueba. */
export type Machine = {
  uid: string
  name: string
  model: string | null
  manufacturer: string | null
  location: string | null
  installDate: string | null
  lastMaintenance: string | null
  active: boolean
}

export type MachineErrorCode =
  | 'invalid-uid'
  | 'not-found'
  | 'forbidden'
  | 'session-expired'
  | 'server-error'
  | 'invalid-response'

export class MachineApiError extends Error {
  readonly code: MachineErrorCode

  constructor(code: MachineErrorCode, message: string) {
    super(message)
    this.code = code
    this.name = 'MachineApiError'
  }
}

/** La URL usa el UID de inventario: por ejemplo, PRENSA-03. */
export function validMachineUid(uid: string): boolean {
  return /^[A-Za-z0-9_-]{1,64}$/.test(uid)
}

function optionalString(value: unknown): string | null {
  return typeof value === 'string' && value.trim() ? value : null
}

export function parseMachine(data: unknown): Machine {
  if (!data || typeof data !== 'object' || Array.isArray(data)) {
    throw new MachineApiError('invalid-response', 'La ficha recibida no tiene un formato válido.')
  }
  const raw = data as Record<string, unknown>
  if (
    typeof raw.uid !== 'string' || !validMachineUid(raw.uid) ||
    typeof raw.name !== 'string' || !raw.name.trim() ||
    typeof raw.active !== 'boolean'
  ) {
    throw new MachineApiError('invalid-response', 'La ficha recibida no tiene un formato válido.')
  }
  return {
    uid: raw.uid,
    name: raw.name,
    model: optionalString(raw.model),
    manufacturer: optionalString(raw.manufacturer),
    location: optionalString(raw.location),
    installDate: optionalString(raw.installDate),
    lastMaintenance: optionalString(raw.lastMaintenance),
    active: raw.active,
  }
}

function requestMachine(uid: string, token: string, signal?: AbortSignal): Promise<Response> {
  return fetch(`/api/machines/${encodeURIComponent(uid)}`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${token}` },
    credentials: 'same-origin',
    cache: 'no-store',
    signal,
  })
}

/**
 * Si el access token ha caducado, solicita uno nuevo al gestor centralizado
 * de sesiones del paso 5C (que serializa la rotación entre pestañas).
 */
export async function getMachine(
  uid: string,
  accessToken: string,
  renewAccess: () => Promise<string | null>,
  signal?: AbortSignal,
): Promise<Machine> {
  if (!validMachineUid(uid)) {
    throw new MachineApiError('invalid-uid', 'El identificador de máquina no es válido.')
  }

  let response = await requestMachine(uid, accessToken, signal)
  if (response.status === 401) {
    const renewed = await renewAccess()
    if (!renewed) {
      throw new MachineApiError('session-expired', 'Tu sesión ha caducado. Vuelve a iniciar sesión.')
    }
    response = await requestMachine(uid, renewed, signal)
  }

  if (response.status === 404) {
    throw new MachineApiError('not-found', 'No existe ninguna máquina con ese identificador.')
  }
  if (response.status === 403) {
    throw new MachineApiError('forbidden', 'No tienes permiso para consultar esta máquina.')
  }
  if (response.status === 401) {
    throw new MachineApiError('session-expired', 'Tu sesión ha caducado. Vuelve a iniciar sesión.')
  }
  if (!response.ok) {
    throw new MachineApiError('server-error', `No se ha podido consultar la ficha (HTTP ${response.status}).`)
  }

  let data: unknown
  try {
    data = await response.json()
  } catch {
    throw new MachineApiError('invalid-response', 'El servidor ha devuelto una ficha no válida.')
  }
  return parseMachine(data)
}
