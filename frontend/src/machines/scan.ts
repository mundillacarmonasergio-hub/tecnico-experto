/** Interpreta el contenido del QR sin abrir URLs de terceros.
 *
 * Las etiquetas generadas por Técnico Experto contienen la URL de la ficha.
 * También admitimos el UID solo para pruebas o etiquetas anteriores.
 */
const UID_PATTERN = /^[A-Za-z0-9_-]{1,64}$/
const MACHINE_PATH = /^\/machines\/([A-Za-z0-9_-]{1,64})$/

export function machineUidFromQr(value: string, siteOrigin: string): string {
  if (typeof value !== 'string' || value.length > 2048) {
    throw new Error('El código QR no tiene un formato válido.')
  }

  const content = value.trim()
  if (UID_PATTERN.test(content)) return content

  let scanned: URL
  let site: URL
  try {
    scanned = new URL(content)
    site = new URL(siteOrigin)
  } catch {
    throw new Error('Este QR no contiene un enlace válido de Técnico Experto.')
  }

  if (
    !['http:', 'https:'].includes(scanned.protocol) ||
    !['http:', 'https:'].includes(site.protocol) ||
    scanned.origin !== site.origin ||
    scanned.username || scanned.password ||
    scanned.search || scanned.hash
  ) {
    throw new Error('El QR debe apuntar a una ficha de este mismo servidor, sin parámetros.')
  }

  const match = MACHINE_PATH.exec(scanned.pathname)
  if (!match) {
    throw new Error('El QR no contiene una ficha de máquina válida.')
  }
  return match[1]
}
