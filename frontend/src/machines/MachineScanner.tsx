import { useEffect, useRef, useState, type ChangeEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import QrScanner from 'qr-scanner'
import { machineUidFromQr } from './scan'
import './MachineScanner.css'

type CameraState = 'idle' | 'starting' | 'active'

function cameraError(error: unknown): string {
  if (error instanceof Error) {
    if (error.name === 'NotAllowedError' || error.name === 'PermissionDeniedError') {
      return 'No se ha autorizado la cámara. Revisa los permisos del navegador.'
    }
    if (error.name === 'NotFoundError' || error.name === 'DevicesNotFoundError') {
      return 'No se ha encontrado ninguna cámara en este dispositivo.'
    }
    if (error.name === 'NotReadableError' || error.name === 'TrackStartError') {
      return 'No se puede acceder a la cámara. Puede estar siendo utilizada por otra aplicación.'
    }
  }
  return 'No se ha podido iniciar la cámara. Comprueba los permisos y que uses HTTPS.'
}

/** El reconocimiento ocurre dentro del navegador: no enviamos imágenes al servidor. */
export function MachineScanner() {
  const navigate = useNavigate()
  const videoRef = useRef<HTMLVideoElement | null>(null)
  const scannerRef = useRef<QrScanner | null>(null)
  const completedRef = useRef(false)
  const unmountedRef = useRef(false)
  const [camera, setCamera] = useState<CameraState>('idle')
  const [busyFile, setBusyFile] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    unmountedRef.current = false
    return () => {
      unmountedRef.current = true
      scannerRef.current?.destroy()
      scannerRef.current = null
    }
  }, [])

  function stopCamera() {
    const scanner = scannerRef.current
    scannerRef.current = null
    scanner?.destroy()
    setCamera('idle')
  }

  function handleDecoded(value: string) {
    if (completedRef.current || unmountedRef.current) return
    try {
      const uid = machineUidFromQr(value, window.location.origin)
      completedRef.current = true
      stopCamera()
      navigate(`/machines/${encodeURIComponent(uid)}`)
    } catch (reason) {
      // No navegamos a enlaces externos ni enviamos su contenido a la API.
      setError(reason instanceof Error ? reason.message : 'Código QR no válido.')
    }
  }

  async function startCamera() {
    if (camera !== 'idle' || scannerRef.current || completedRef.current) return
    if (!window.isSecureContext || !navigator.mediaDevices?.getUserMedia) {
      setError('La cámara requiere HTTPS (o localhost en el propio ordenador) y un navegador compatible.')
      return
    }
    const video = videoRef.current
    if (!video) return

    setError('')
    setCamera('starting')
    const scanner = new QrScanner(video, (result) => handleDecoded(result.data), {
      preferredCamera: 'environment',
      maxScansPerSecond: 6,
      highlightScanRegion: true,
      returnDetailedScanResult: true,
    })
    scannerRef.current = scanner

    try {
      await scanner.start()
      if (unmountedRef.current || scannerRef.current !== scanner) {
        scanner.destroy()
        return
      }
      setCamera('active')
    } catch (reason) {
      if (!unmountedRef.current && scannerRef.current === scanner) {
        scannerRef.current = null
        scanner.destroy()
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
            {busyFile ? 'Leyendo imagen...' : 'Leer QR desde una imagen'}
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
      </section>
    </main>
  )
}
