import { useEffect, useRef, useState, type ChangeEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import QrScanner from 'qr-scanner'
import { machineUidFromQr } from './scan'
import './MachineScanner.css'

type CameraState = 'idle' | 'starting' | 'active'

function cameraError(reason: unknown): string {
  const name = reason instanceof Error ? reason.name : ''
  const message = reason instanceof Error
    ? reason.message
    : typeof reason === 'string' ? reason : ''

  if (name === 'NotAllowedError' || name === 'PermissionDeniedError' || name === 'SecurityError') {
    return 'El navegador ha bloqueado la cámara. Revisa los permisos de este sitio.'
  }
  if (name === 'NotFoundError' || name === 'DevicesNotFoundError' || /Camera not found/i.test(message)) {
    return 'No se ha encontrado una cámara disponible.'
  }
  if (name === 'NotReadableError' || name === 'TrackStartError') {
    return 'La cámara está ocupada o no puede iniciarse. Cierra otras aplicaciones que la estén usando.'
  }
  if (name === 'AbortError') {
    return 'El inicio del vídeo se ha interrumpido. Espera un momento y vuelve a intentarlo.'
  }
  if (name === 'OverconstrainedError') {
    return 'La cámara no cumple los requisitos solicitados.'
  }
  const detail = [name, message].filter(Boolean).join(': ').slice(0, 180)
  return detail
    ? `No se ha podido iniciar la cámara (${detail}).`
    : 'No se ha podido iniciar la cámara. Comprueba los permisos y vuelve a intentarlo.'
}

/** Los fotogramas y las imágenes QR se procesan en el propio navegador. */
export function MachineScanner() {
  const navigate = useNavigate()
  const videoRef = useRef<HTMLVideoElement | null>(null)
  const scannerRef = useRef<QrScanner | null>(null)
  const startingRef = useRef<Promise<void> | null>(null)
  // Invalida operaciones asíncronas anteriores si se pulsa Detener o se abandona la pantalla.
  const generationRef = useRef(0)
  const completedRef = useRef(false)
  const unmountedRef = useRef(false)
  const navigationTimerRef = useRef<number | null>(null)

  const [camera, setCamera] = useState<CameraState>('idle')
  const [busyFile, setBusyFile] = useState(false)
  const [error, setError] = useState('')
  const [detectedUid, setDetectedUid] = useState<string | null>(null)

  useEffect(() => {
    unmountedRef.current = false
    return () => {
      unmountedRef.current = true
      generationRef.current += 1
      if (navigationTimerRef.current !== null) {
        window.clearTimeout(navigationTimerRef.current)
        navigationTimerRef.current = null
      }
      scannerRef.current?.destroy()
      scannerRef.current = null
    }
  }, [])

  function stopCamera() {
    generationRef.current += 1
    // No destruir al pulsar Detener: destroy() libera el vídeo de forma
    // asíncrona y puede interferir con el siguiente arranque.
    scannerRef.current?.stop()
    setCamera('idle')
  }

  function handleDecoded(value: string) {
    if (completedRef.current || unmountedRef.current) return
    try {
      const uid = machineUidFromQr(value, window.location.origin)
      completedRef.current = true
      stopCamera()
      setDetectedUid(uid)
      setError('')
      // El QR se valida inmediatamente. Una confirmación breve facilita
      // percibir la transición, sin simular que la máquina ya se ha consultado.
      const delay = window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 0 : 750
      if (delay === 0) {
        navigate(`/machines/${encodeURIComponent(uid)}`)
      } else {
        navigationTimerRef.current = window.setTimeout(() => {
          navigationTimerRef.current = null
          if (!unmountedRef.current) navigate(`/machines/${encodeURIComponent(uid)}`)
        }, delay)
      }
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Código QR no válido.')
    }
  }

  async function startCamera() {
    if (camera !== 'idle' || busyFile || completedRef.current) return
    if (!window.isSecureContext || !navigator.mediaDevices?.getUserMedia) {
      setError('La cámara requiere HTTPS (o localhost en el propio ordenador) y un navegador compatible.')
      return
    }
    const video = videoRef.current
    if (!video) return

    const generation = ++generationRef.current
    setError('')
    setCamera('starting')

    try {
      // Si se detuvo mientras abría la cámara, esperamos a que termine
      // la solicitud anterior antes de lanzar una nueva.
      if (startingRef.current) {
        try {
          await startingRef.current
        } catch {
          // La solicitud anterior fue cancelada/falló: podemos reintentar.
        }
      }
      if (unmountedRef.current || generationRef.current !== generation) return

      let scanner = scannerRef.current
      if (!scanner) {
        scanner = new QrScanner(video, (result) => handleDecoded(result.data), {
          preferredCamera: 'environment',
          maxScansPerSecond: 6,
          highlightScanRegion: true,
          returnDetailedScanResult: true,
        })
        scannerRef.current = scanner
      }

      const opening = scanner.start()
      startingRef.current = opening
      try {
        await opening
      } finally {
        if (startingRef.current === opening) startingRef.current = null
      }

      if (unmountedRef.current || generationRef.current !== generation || completedRef.current) return
      setCamera('active')
    } catch (reason) {
      if (!unmountedRef.current && generationRef.current === generation) {
        scannerRef.current?.stop()
        setCamera('idle')
        setError(cameraError(reason))
      }
    }
  }

  async function scanFile(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0]
    event.target.value = ''
    if (!file || completedRef.current) return
    if (!file.type.startsWith('image/') || file.size > 10 * 1024 * 1024) {
      setError('Selecciona una imagen de hasta 10 MB.')
      return
    }

    stopCamera()
    setError('')
    setBusyFile(true)
    try {
      const result = await QrScanner.scanImage(file, { returnDetailedScanResult: true })
      handleDecoded(result.data)
    } catch {
      if (!unmountedRef.current) {
        setError('No se ha podido leer un código QR de esa imagen.')
      }
    } finally {
      if (!unmountedRef.current) setBusyFile(false)
    }
  }

  return (
    <main className="scanner-page">
      <nav className="scanner-nav" aria-label="Navegación">
        <Link to="/">← Volver al panel</Link>
      </nav>
      <section className="scanner-card" aria-labelledby="scanner-heading">
        <h1 id="scanner-heading">Escanear QR de una máquina</h1>
        <p>
          Enfoca la etiqueta de Técnico Experto. Al reconocerla abriremos la
          ficha de la máquina con tu sesión actual.
        </p>

        {detectedUid ? (
          <div className="scanner-success" role="status" aria-live="polite">
            <span className="scanner-success-icon" aria-hidden="true">✓</span>
            <h2>QR reconocido</h2>
            <p>Abriendo ficha de la máquina <strong>{detectedUid}</strong>…</p>
            <span className="scanner-success-progress" aria-hidden="true" />
          </div>
        ) : (
          <>
            <div className={camera === 'idle' ? 'scanner-preview scanner-preview-idle' : 'scanner-preview'}>
              <video ref={videoRef} muted playsInline aria-label="Vista de la cámara para leer códigos QR" />
              {camera === 'idle' && <p>Cámara apagada</p>}
              {camera === 'starting' && <p role="status">Solicitando acceso a la cámara...</p>}
            </div>
            <div className="scanner-actions">
              {camera === 'idle' ? (
                <button type="button" onClick={() => void startCamera()} disabled={busyFile}>
                  Activar cámara
                </button>
              ) : (
                <button type="button" onClick={stopCamera}>
                  Detener cámara
                </button>
              )}
              <label className="scanner-file-label" htmlFor="qr-image">
                {busyFile ? 'Analizando imagen…' : 'Leer QR desde una imagen'}
              </label>
              <input
                id="qr-image"
                type="file"
                accept="image/*"
                onChange={(event) => void scanFile(event)}
                disabled={busyFile}
                className="scanner-file-input"
              />
            </div>

            {error && <p role="alert" className="scanner-error">{error}</p>}
            <p className="scanner-help">
              La cámara del móvil necesita una conexión HTTPS. Si no puedes utilizarla,
              selecciona una foto del QR o vuelve al panel e introduce el código a mano.
              La imagen se analiza localmente en el navegador.
            </p>
          </>
        )}
      </section>
    </main>
  )
}
