import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type FormEvent,
} from 'react'
import {
  BrowserRouter,
  Navigate,
  Route,
  Routes,
  useNavigate,
} from 'react-router'
import { login, logoutSession, refreshSession, type Session } from './auth/api'
import './App.css'

function Login({
  onAuthenticated,
  notice,
}: {
  onAuthenticated: (session: Session) => void
  notice: string
}) {
  const navigate = useNavigate()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setLoading(true)
    setError('')

    try {
      const next = await login(username, password)
      onAuthenticated(next)
      navigate('/', { replace: true })
    } catch (err) {
      setError(err instanceof Error ? err.message : 'No se pudo iniciar sesión.')
    } finally {
      setLoading(false)
    }
  }

  return (
    <main className="panel">
      <h1>Técnico Experto</h1>
      <p>Accede al sistema de asistencia industrial.</p>
      {notice && <p role="alert" className="error">{notice}</p>}

      <form onSubmit={handleSubmit} className="login-form">
        <label htmlFor="username">Usuario</label>
        <input
          id="username"
          value={username}
          onChange={(event) => setUsername(event.target.value)}
          autoComplete="username"
          required
        />

        <label htmlFor="password">Contraseña</label>
        <input
          id="password"
          type="password"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
          autoComplete="current-password"
          required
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
  const [status, setStatus] = useState('Verificando usuario...')
  const [refreshResult, setRefreshResult] = useState('')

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
        if (active) setStatus('Identidad verificada correctamente.')
      } catch {
        if (active && !controller.signal.aborted) {
          setStatus('No se ha podido verificar la identidad.')
        }
      }
    }
    void verifyUser()

    return () => {
      active = false
      controller.abort()
    }
  }, [accessToken, onRefresh])

  async function testRefresh() {
    setRefreshResult('Renovando...')
    const renewed = await onRefresh()
    setRefreshResult(
      renewed ? 'Token renovado correctamente.' : 'No se pudo renovar la sesión.',
    )
  }

  return (
    <main className="panel">
      <h1>Panel principal</h1>
      <p>Bienvenido a Técnico Experto.</p>
      <p role="status">{status}</p>

      {import.meta.env.DEV && (
        <>
          <button type="button" onClick={() => void testRefresh()} disabled={loggingOut}>
            Probar renovación (desarrollo)
          </button>
          {refreshResult && <p role="status">{refreshResult}</p>}
        </>
      )}

      {logoutError && <p role="alert" className="error">{logoutError}</p>}
      <button type="button" onClick={onLogout} disabled={loggingOut}>
        {loggingOut ? 'Cerrando sesión...' : 'Cerrar sesión'}
      </button>
    </main>
  )
}

export default function App() {
  const [session, setSession] = useState<Session | null>(null)
  const [initializing, setInitializing] = useState(true)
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
      {initializing ? (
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
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      )}
    </BrowserRouter>
  )
}
