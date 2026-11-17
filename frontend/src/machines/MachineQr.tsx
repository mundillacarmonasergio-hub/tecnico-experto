import { useRef, useState } from 'react'
import { QRCodeSVG } from 'qrcode.react'
import { isLoopbackLink, machineLink } from './qr'

interface MachineQrProps {
  uid: string
  name: string
}

/** El QR contiene solamente un enlace; nunca lleva el JWT ni cookies. */
export function MachineQr({ uid, name }: MachineQrProps) {
  const qrRef = useRef<SVGSVGElement>(null)
  const [feedback, setFeedback] = useState('')
  const link = machineLink(uid, window.location.origin)
  const localOnly = isLoopbackLink(link)

  async function copyLink() {
    try {
      await navigator.clipboard.writeText(link)
      setFeedback('Enlace copiado.')
    } catch {
      setFeedback('No se pudo copiar automáticamente. Puedes seleccionar la dirección de abajo.')
    }
  }

  function downloadQr() {
    const svg = qrRef.current
    if (!svg) {
      setFeedback('No se pudo generar el archivo SVG.')
      return
    }

    const clone = svg.cloneNode(true) as SVGSVGElement
    clone.setAttribute('xmlns', 'http://www.w3.org/2000/svg')
    const content = new XMLSerializer().serializeToString(clone)
    const objectUrl = URL.createObjectURL(new Blob([content], { type: 'image/svg+xml;charset=utf-8' }))

    const anchor = document.createElement('a')
    anchor.href = objectUrl
    anchor.download = `QR-${uid}.svg`
    document.body.appendChild(anchor)
    anchor.click()
    anchor.remove()
    window.setTimeout(() => URL.revokeObjectURL(objectUrl), 1000)
    setFeedback('QR descargado. El archivo es una imagen SVG.')
  }

  return (
    <section className="machine-qr-section" aria-labelledby="machine-qr-heading">
      <h2 id="machine-qr-heading">Código QR de la máquina</h2>
      <p>Escanéalo con la cámara del móvil para abrir directamente esta ficha.</p>

      <div className="machine-qr-label">
        <p className="machine-qr-label-heading">TÉCNICO EXPERTO</p>
        <p className="machine-qr-label-name">{name}</p>
        <p className="machine-qr-label-uid">ID: {uid}</p>
        <QRCodeSVG
          ref={qrRef}
          value={link}
          size={232}
          level="M"
          marginSize={4}
          title={`QR para abrir la ficha de ${uid}`}
          bgColor="#ffffff"
          fgColor="#111111"
        />
        <p className="machine-qr-label-url">{link}</p>
      </div>

      {localOnly ? (
        <p className="machine-qr-warning" role="note">
          Esta dirección utiliza localhost: este QR solamente sirve en este ordenador.
          Para probarlo con el teléfono, abre la aplicación desde una dirección de red
          accesible desde el móvil, o despliega la aplicación con HTTPS.
        </p>
      ) : (
        <p className="machine-qr-info">
          El teléfono debe poder acceder a esta dirección. En producción usa HTTPS.
        </p>
      )}

      <div className="machine-qr-actions">
        <button type="button" onClick={() => void copyLink()}>Copiar enlace</button>
        <button type="button" onClick={downloadQr}>Descargar QR (SVG)</button>
        <button type="button" onClick={() => window.print()}>Imprimir etiqueta</button>
      </div>
      {feedback && <p role="status" className="machine-qr-feedback">{feedback}</p>}
    </section>
  )
}
