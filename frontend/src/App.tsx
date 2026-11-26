import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type FormEvent,
  type ReactNode,
} from 'react'
import {
  BrowserRouter,
  Navigate,
  Route,
  Routes,
  useNavigate,
  useLocation,
  Link,
} from 'react-router'
import { login, logoutSession, refreshSession, type Session } from './auth/api'
import { MachinePage } from './machines/MachinePage'
import { MachineScanner } from './machines/MachineScanner'
import { AdminQrPage } from './machines/AdminQrPage'
import { validMachineUid } from './machines/api'
import { MachineOpening, MACHINE_OPENING_DURATION_MS } from './machines/MachineOpening'
import { AdminOffice } from './AdminOffice'
import { ParticipationReminders } from './incidents/ParticipationReminders'
import { SplashScreen } from './SplashScreen'
import './App.css'

function WorkspaceIcon({ kind }: { kind: 'brand' | 'machine' | 'admin' | 'logout' }) {
  return <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
    {kind === 'brand' && <><path d="M12 2 3 7v10l9 5 9-5V7l-9-5Z"/><path d="m3 7 9 5 9-5M12 12v10M7.5 4.5l9 5"/></>}
    {kind === 'machine' && <><rect x="3" y="4" width="18" height="16" rx="3"/><path d="M7 8h10M7 12h4M7 16h2M15 13l2 3 2-3"/></>}
    {kind === 'admin' && <><path d="M12 22s8-4 8-11V5l-8-3-8 3v6c0 7 8 11 8 11Z"/><path d="m9 12 2 2 4-4"/></>}
    {kind === 'logout' && <><path d="M10 17l5-5-5-5M15 12H3M13 3h6a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-6"/></>}
  </svg>
}

function Login({
  onAuthenticated,
  notice,
}: {
  onAuthenticated: (session: Session) => void
  notice: string
}) {
  const navigate = useNavigate()
  const location = useLocation()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [otp, setOtp] = useState('')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setLoading(true)
    setError('')

    try {
      const next = await login(username, password, otp || undefined)
      onAuthenticated(next)
      const from = (location.state as { from?: unknown } | null)?.from
      const destination = typeof from === 'string' && (/^\/machines\/[A-Za-z0-9_-]{1,64}$/.test(from) || /^\/admin\/machines\/[A-Za-z0-9_-]{1,64}\/qr$/.test(from) || from === '/scan' || from === '/admin')
        ? from
        : '/'
      navigate(destination, { replace: true })
    } catch (err) {
      setError(err instanceof Error ? err.message : 'No se pudo iniciar sesión.')
    } finally {
      setOtp('')
      setLoading(false)
    }
  }

  return (
    <main className="panel login-panel">
      <header className="login-header">
        <div className="workspace-icon workspace-icon--brand"><WorkspaceIcon kind="brand" /></div>
        <p className="workspace-eyebrow">ASISTENCIA INDUSTRIAL</p>
        <h1>Técnico Experto</h1>
        <p className="login-subtitle">Inicia sesión para acceder a tu área de trabajo.</p>
      </header>
      {notice && <p role="alert" className="error">{notice}</p>}

      <form onSubmit={handleSubmit} className="login-form">
        <label htmlFor="username">Usuario</label>
        <input
          id="username"
          value={username}
          onChange={(event) => setUsername(event.target.value)}
          placeholder="Tu usuario"
          autoComplete="username"
          required
        />

        <label htmlFor="password">Contraseña</label>
        <input
          id="password"
          type="password"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
          placeholder="Tu contraseña"
          autoComplete="current-password"
          required
        />

        <label htmlFor="otp">Código de seguridad (administradores)</label>
        <input
          id="otp"
          value={otp}
          onChange={(event) => setOtp(event.target.value.replace(/[^0-9]/g, '').slice(0, 6))}
          inputMode="numeric"
          autoComplete="one-time-code"
          maxLength={6}
          placeholder="6 dígitos, si tienes doble factor"
        />
        {error && <p role="alert" className="error">{error}</p>}
        <button type="submit" disabled={loading}>
          {loading ? 'Accediendo...' : 'Iniciar sesión'}
        </button>
      </form>
    </main>
  )
}

function Dashboard({
  accessToken,
  onRefresh,
  onLogout,
  loggingOut,
  logoutError,
}: {
  accessToken: string
  onRefresh: () => Promise<string | null>
  onLogout: () => void
  loggingOut: boolean
  logoutError: string
}) {
  const [verification, setVerification] = useState<'checking' | 'verified' | 'unavailable'>('checking')
  const [isAdmin, setIsAdmin] = useState(false)
  const [machineUid, setMachineUid] = useState('')
  const [machineError, setMachineError] = useState('')
  const [openingUid, setOpeningUid] = useState<string | null>(null)
  const openingTimer = useRef<number | null>(null)
  const navigate = useNavigate()

  useEffect(() => () => {
    if (openingTimer.current !== null) window.clearTimeout(openingTimer.current)
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    let active = true

    async function verifyUser() {
      try {
        let response = await fetch('/api/users/me', {
          headers: { Authorization: `Bearer ${accessToken}` },
          signal: controller.signal,
        })
        if (response.status === 401) {
          const renewed = await onRefresh()
          if (!active || !renewed) return
          response = await fetch('/api/users/me', {
            headers: { Authorization: `Bearer ${renewed}` },
            signal: controller.signal,
          })
        }
        if (!response.ok) throw new Error(`HTTP ${response.status}`)
        const profile: unknown = await response.json()
        const isUserAdmin = !!profile && typeof profile === 'object' && 'role' in profile && profile.role === 'ADMIN'
        if (active) {
          setVerification('verified')
          setIsAdmin(isUserAdmin)
        }
      } catch {
        if (active && !controller.signal.aborted) {
          setIsAdmin(false)
          setVerification('unavailable')
        }
      }
    }
    void verifyUser()

    return () => {
      active = false
      controller.abort()
    }
  }, [accessToken, onRefresh])

  return (
    <main className="panel dashboard-panel">
      <header className="dashboard-header">
        <div className="workspace-brand-row">
          <div className="workspace-icon workspace-icon--brand"><WorkspaceIcon kind="brand" /></div>
          <h1>Panel principal</h1>
        </div>
        <p role="status" className={`dashboard-session dashboard-session--${verification}`}>
          {verification === 'checking' && 'Comprobando sesión…'}
          {verification === 'verified' && 'Sesión verificada'}
          {verification === 'unavailable' && 'No se ha podido verificar la sesión'}
        </p>
      </header>

      {openingUid ? (
        <MachineOpening uid={openingUid} method="manual" />
      ) : (
        <div className={'dashboard-tools' + (isAdmin ? ' dashboard-tools--admin' : '')}>
      <section className="machine-access" aria-label="Acceso a máquinas">
        <div className="workspace-card-heading"><div className="workspace-icon"><WorkspaceIcon kind="machine" /></div><div><h2>Consultar una máquina</h2><p>Accede a su ficha e incidencias.</p></div></div>
        <Link className="dashboard-scan-link" to="/scan">
          <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false">
            <path d="M3 8V3h5M16 3h5v5M21 16v5h-5M8 21H3v-5M3 12h18" />
          </svg>
          <span>Escanear QR con la cámara o desde una imagen</span>
        </Link>
        <form onSubmit={(event) => {
          event.preventDefault()
          const uid = machineUid.trim().toUpperCase()
          if (!validMachineUid(uid)) {
            setMachineError('Introduce un identificador válido (letras, números, guiones o guion bajo).')
            return
          }
          if (openingTimer.current !== null) return
          setMachineError('')
          setOpeningUid(uid)
          openingTimer.current = window.setTimeout(() => {
            openingTimer.current = null
            navigate(`/machines/${encodeURIComponent(uid)}`)
          }, MACHINE_OPENING_DURATION_MS)
        }}>
          <label htmlFor="machine-uid">Código de máquina</label>
          <input
            id="machine-uid"
            value={machineUid}
            onChange={(event) => setMachineUid(event.target.value)}
            placeholder="Introduce el código de máquina"
            required
          />
          <button className="dashboard-open-button" type="submit">Abrir ficha</button>
        </form>
        {machineError && <p role="alert" className="machine-input-error">{machineError}</p>}
      </section>

      {isAdmin && (
        <section className="machine-access dashboard-admin" aria-label="Administración del sistema">
          <div className="workspace-card-heading"><div className="workspace-icon"><WorkspaceIcon kind="admin" /></div><div><h2>Administración del sistema</h2><p>Gestiona usuarios, maquinaria e incidencias.</p></div></div>
          <Link className="dashboard-admin-link" to="/admin">Acceder al panel de administración <span aria-hidden="true">→</span></Link>
        </section>
      )}
        </div>
      )}

      <footer className="dashboard-logout">
        {logoutError && <p role="alert" className="error">{logoutError}</p>}
        <button type="button" onClick={onLogout} disabled={loggingOut}>
          <WorkspaceIcon kind="logout" />{loggingOut ? 'Cerrando sesión...' : 'Cerrar sesión'}
        </button>
      </footer>
    </main>
  )
}

function RequireSession({ session, children }: { session: Session | null; children: ReactNode }) {
  const location = useLocation()
  if (session) return children
  return <Navigate to="/login" replace state={{ from: location.pathname }} />
}

export default function App() {
  const [session, setSession] = useState<Session | null>(null)
  const [initializing, setInitializing] = useState(true)
  const [showSplash, setShowSplash] = useState(true)
  const finishSplash = useCallback(() => setShowSplash(false), [])
  const [notice, setNotice] = useState('')
  const [logoutError, setLogoutError] = useState('')
  const [loggingOut, setLoggingOut] = useState(false)

  const epoch = useRef(0)
  const renewal = useRef<Promise<string | null> | null>(null)
  const sessionChannel = useRef<BroadcastChannel | null>(null)

  // Sincroniza el login/logout con otras pestañas del mismo origen.
  // Solo enviamos el tipo de evento; nunca enviamos contraseñas ni tokens.
  useEffect(() => {
    if (typeof BroadcastChannel === 'undefined') return
    const channel = new BroadcastChannel('tecnico-experto-session-events')
    sessionChannel.current = channel
    channel.onmessage = (event: MessageEvent<unknown>) => {
      if (event.data === 'login' || event.data === 'logout') {
        epoch.current += 1
        window.location.reload()
      }
    }
    return () => {
      sessionChannel.current = null
      channel.close()
    }
  }, [])

  // Recuperar sesión desde la cookie HttpOnly al cargar o recargar la aplicación.
  // El frontend nunca necesita leer la cookie.
  useEffect(() => {
    let active = true
    const generation = epoch.current

    async function restore() {
      try {
        const restored = await refreshSession()
        if (active && generation === epoch.current) setSession(restored)
      } catch {
        // Un usuario sin cookie simplemente verá el login.
      } finally {
        if (active) setInitializing(false)
      }
    }
    void restore()

    return () => { active = false }
  }, [])

  const renewAccess = useCallback(async (): Promise<string | null> => {
    if (renewal.current) return renewal.current
    const generation = epoch.current

    const pending = (async () => {
      try {
        const renewed = await refreshSession()
        if (generation !== epoch.current) return null
        setSession(renewed)
        return renewed.accessToken
      } catch {
        if (generation === epoch.current) {
          setSession(null)
          setNotice('La sesión ha caducado. Vuelve a identificarte.')
        }
        return null
      }
    })()

    renewal.current = pending
    try {
      return await pending
    } finally {
      if (renewal.current === pending) renewal.current = null
    }
  }, [])

  // Renovar antes de que expire el JWT; el intervalo depende de expiresIn.
  useEffect(() => {
    if (!session || loggingOut) return
    const milliseconds = Math.max(1000, (session.expiresIn - 60) * 1000)
    const timer = window.setTimeout(() => { void renewAccess() }, milliseconds)
    return () => window.clearTimeout(timer)
  }, [session, loggingOut, renewAccess])

  function handleAuthenticated(next: Session) {
    epoch.current += 1
    setSession(next)
    setNotice('')
    setLogoutError('')
    sessionChannel.current?.postMessage('login')
  }

  async function handleLogout() {
    if (loggingOut) return
    setLoggingOut(true)
    setLogoutError('')

    try {
      // Una renovación rotatoria debe concluir antes de revocar la cookie actual.
      if (renewal.current) await renewal.current
      await logoutSession()
      epoch.current += 1
      setSession(null)
      setNotice('')
      sessionChannel.current?.postMessage('logout')
    } catch {
      // No fingir un logout si no se ha podido revocar la cookie HttpOnly.
      setLogoutError('No se ha podido confirmar el cierre de sesión. Vuelve a intentarlo.')
    } finally {
      setLoggingOut(false)
    }
  }

  return (
    <BrowserRouter>
      {session && !initializing && !showSplash && <ParticipationReminders accessToken={session.accessToken} onRefresh={renewAccess} />}
      {showSplash ? (
        <SplashScreen onFinish={finishSplash} />
      ) : initializing ? (
        <main className="panel" role="status">Recuperando sesión...</main>
      ) : (
        <Routes>
          <Route
            path="/login"
            element={session ? (
              <Navigate to="/" replace />
            ) : (
              <Login onAuthenticated={handleAuthenticated} notice={notice} />
            )}
          />
          <Route
            path="/"
            element={session ? (
              <Dashboard
                accessToken={session.accessToken}
                onRefresh={renewAccess}
                onLogout={() => void handleLogout()}
                loggingOut={loggingOut}
                logoutError={logoutError}
              />
            ) : (
              <Navigate to="/login" replace />
            )}
          />
          <Route
            path="/scan"
            element={
              <RequireSession session={session}>
                <MachineScanner />
              </RequireSession>
            }
          />
          <Route
            path="/admin"
            element={
              <RequireSession session={session}>
                <AdminOffice accessToken={session?.accessToken ?? ''} onRefresh={renewAccess} />
              </RequireSession>
            }
          />
          <Route
            path="/admin/machines/:uid/qr"
            element={
              <RequireSession session={session}>
                <AdminQrPage accessToken={session?.accessToken ?? ''} onRefresh={renewAccess} />
              </RequireSession>
            }
          />
          <Route
            path="/machines/:uid"
            element={
              <RequireSession session={session}>
                <MachinePage
                  accessToken={session?.accessToken ?? ''}
                  onRefresh={renewAccess}
                  onLogout={() => void handleLogout()}
                  loggingOut={loggingOut}
                  logoutError={logoutError}
                />
              </RequireSession>
            }
          />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      )}
    </BrowserRouter>
  )
}
