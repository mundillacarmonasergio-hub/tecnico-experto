// El patrón coincide con el identificador validado por la API de máquinas.

/** Crea enlaces a fichas de máquinas; no incorpora credenciales ni tokens. */
export function machineLink(uid: string, origin: string): string {
  if (!/^[A-Za-z0-9_-]{1,64}$/.test(uid)) {
    throw new Error('Identificador de máquina inválido.')
  }

  let url: URL
  try {
    url = new URL(origin)
  } catch {
    throw new Error('La dirección del sitio no es válida.')
  }

  if (
    (url.protocol !== 'https:' && url.protocol !== 'http:') ||
    url.username || url.password || url.pathname !== '/' || url.search || url.hash
  ) {
    throw new Error('Solo se admite el origen HTTP(S) del sitio, sin credenciales ni rutas.')
  }

  return new URL(`/machines/${encodeURIComponent(uid)}`, url.origin).href
}

/** localhost y loopback son inaccesibles desde otro equipo o teléfono. */
export function isLoopbackLink(link: string): boolean {
  const host = new URL(link).hostname.toLowerCase()
  return host === 'localhost' || host === '127.0.0.1' || host === '[::1]'
}
