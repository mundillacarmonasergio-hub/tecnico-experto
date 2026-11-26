import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { getMachine, MachineApiError, type Machine } from './api'
import { IncidentPanel } from '../incidents/IncidentPanel'
import './MachinePage.css'

type Props = {
  accessToken: string
  onRefresh: () => Promise<string | null>
  onLogout: () => void
  loggingOut: boolean
  logoutError: string
}

type ViewState =
  | { kind: 'loading' }
  | { kind: 'ready'; uid: string; machine: Machine }
  | { kind: 'error'; uid: string; message: string }

function display(value: string | null): string {
  return value ?? 'No consta'
}

export function MachinePage({ accessToken, onRefresh, onLogout, loggingOut, logoutError }: Props) {
  const { uid } = useParams<'uid'>()
  const [view, setView] = useState<ViewState>({ kind: 'loading' })
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    let mounted = true

    async function loadMachine() {
      try {
        const machine = await getMachine(uid ?? '', accessToken, onRefresh, controller.signal)
        if (mounted) setView({ kind: 'ready', uid: uid ?? '', machine })
      } catch (error) {
        if (mounted && !controller.signal.aborted) {
          const message = error instanceof MachineApiError
            ? error.message
            : 'No se ha podido conectar con el servidor.'
          setView({ kind: 'error', uid: uid ?? '', message })
        }
      }
    }

    void loadMachine()
    return () => {
      mounted = false
      controller.abort()
    }
  }, [uid, accessToken, onRefresh, reloadKey])

  const visibleView = view.kind !== 'loading' && view.uid !== uid
    ? { kind: 'loading' as const }
    : view

  return (
    <main className="machine-page">
      <nav className="machine-nav" aria-label="Navegación de máquinas">
        <Link to="/">← Volver al panel</Link>
        <button type="button" onClick={onLogout} disabled={loggingOut}>
          {loggingOut ? 'Cerrando sesión...' : 'Cerrar sesión'}
        </button>
      </nav>

      {logoutError && <p role="alert" className="machine-alert">{logoutError}</p>}

      {visibleView.kind === 'loading' && <p role="status">Cargando ficha de máquina...</p>}

      {visibleView.kind === 'error' && (
        <section className="machine-card" aria-labelledby="machine-error-title">
          <h1 id="machine-error-title">No se puede mostrar la máquina</h1>
          <p role="alert">{visibleView.message}</p>
          <button type="button" onClick={() => { setView({ kind: 'loading' }); setReloadKey((value) => value + 1) }}>
            Reintentar
          </button>
        </section>
      )}

      {visibleView.kind === 'ready' && (
        <article className="machine-card" aria-labelledby="machine-title">
          <div className="machine-heading">
            <div className="machine-title-group">
              <div className="workspace-icon" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round"><rect x="3" y="4" width="18" height="16" rx="3"/><path d="M7 8h10M7 12h4M7 16h2M15 13l2 3 2-3"/></svg></div>
              <div><p className="machine-eyebrow">FICHA TÉCNICA <span className="machine-eyebrow-uid">{visibleView.machine.uid}</span></p>
              <h1 id="machine-title">{visibleView.machine.name}</h1></div>
            </div>
            <span className={visibleView.machine.active ? 'machine-status-active' : 'machine-status-inactive'}>
              {visibleView.machine.active ? 'Ficha activa' : 'Ficha inactiva'}
            </span>
          </div>

          <dl className="machine-fields">
            <div><dt>Identificador</dt><dd>{visibleView.machine.uid}</dd></div>
            <div><dt>Modelo</dt><dd>{display(visibleView.machine.model)}</dd></div>
            <div><dt>Fabricante</dt><dd>{display(visibleView.machine.manufacturer)}</dd></div>
            <div><dt>Ubicación</dt><dd>{display(visibleView.machine.location)}</dd></div>
            <div><dt>Fecha de instalación</dt><dd>{display(visibleView.machine.installDate)}</dd></div>
            <div><dt>Último mantenimiento</dt><dd>{display(visibleView.machine.lastMaintenance)}</dd></div>
          </dl>

          <IncidentPanel key={visibleView.machine.uid} uid={visibleView.machine.uid}
            accessToken={accessToken} onRefresh={onRefresh} active={visibleView.machine.active} />
        </article>
      )}
    </main>
  )
}
