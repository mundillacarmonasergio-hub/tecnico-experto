import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import type { Machine } from './machines/api'
import type { Page, Incident } from './incidents/api'
import './AdminOffice.css'

type Role = 'ADMIN' | 'TECNICO' | 'OPERARIO'
type User = { id: string; username: string; displayName: string; role: Role; enabled: boolean }
type Props = { accessToken: string; onRefresh: () => Promise<string | null> }
type MachineForm = { uid: string; name: string; model: string; manufacturer: string; location: string; installDate: string; lastMaintenance: string }
const emptyMachine: MachineForm = { uid: '', name: '', model: '', manufacturer: '', location: '', installDate: '', lastMaintenance: '' }
const emptyUser = { username: '', displayName: '', password: '', role: 'OPERARIO' as Role }

export function AdminOffice({ accessToken, onRefresh }: Props) {
  const [profile, setProfile] = useState<{ id: string; role: Role } | null>(null)
  const [users, setUsers] = useState<Page<User> | null>(null)
  const [machines, setMachines] = useState<Page<Machine> | null>(null)
  const [up, setUp] = useState(0)
  const [mp, setMp] = useState(0)
  const [incidentMachine, setIncidentMachine] = useState<string | null>(null)
  const [scrollTarget, setScrollTarget] = useState<{ id: string } | null>(null)
  const [incidentPage, setIncidentPage] = useState(0)
  const [incidents, setIncidents] = useState<Page<Incident> | null>(null)
  const [searchParams] = useSearchParams()
  const [tab, setTab] = useState<'users' | 'machines'>(() => searchParams.get('tab') === 'machines' ? 'machines' : 'users')
  const [uf, setUf] = useState(emptyUser)
  const [mf, setMf] = useState(emptyMachine)
  const [editing, setEditing] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [revision, setRevision] = useState(0)
  const request = useCallback(async <T,>(path: string, method = 'GET', body?: object): Promise<T> => {
    const send = (token: string) => fetch(path, { method, headers: { Authorization: 'Bearer ' + token,
      ...(body ? { 'Content-Type': 'application/json' } : {}) },
      ...(body ? { body: JSON.stringify(body) } : {}), credentials: 'same-origin', cache: 'no-store' })
    let response = await send(accessToken)
    if (response.status === 401) {
      const token = await onRefresh()
      if (token) response = await send(token)
    }
    if (!response.ok) {
      if (response.status === 405 && method === 'GET' && path.startsWith('/api/users?')) {
        throw new Error('No se puede cargar el listado de usuarios (HTTP 405). Comprueba que el backend esté actualizado y reiniciado.')
      }
      const data = await response.json().catch(() => null)
      throw new Error(typeof data?.detail === 'string' ? data.detail : 'Error HTTP ' + response.status)
    }
    return response.status === 204 ? undefined as T : await response.json() as T
  }, [accessToken, onRefresh])

  useEffect(() => {
    let cancelled = false
    void (async () => {
      try {
        const me = await request<{ id: string; role: Role }>('/api/users/me')
        if (cancelled) return
        setProfile(me)
        if (me.role !== 'ADMIN') return
        if (tab === 'users') {
          const data = await request<Page<User>>('/api/users?size=20&page=' + up)
          if (!cancelled) setUsers(data)
        } else {
          const data = await request<Page<Machine>>('/api/machines?size=20&page=' + mp)
          if (!cancelled) setMachines(data)
          if (incidentMachine) {
            const rows = await request<Page<Incident>>('/api/machines/' + encodeURIComponent(incidentMachine) + '/incidents?size=20&page=' + incidentPage)
            if (!cancelled) setIncidents(rows)
          }
        }
      } catch (e) {
        if (!cancelled) setError(e instanceof Error ? e.message : 'Error de conexión')
      }
    })()
    return () => { cancelled = true }
  }, [request, tab, up, mp, revision, incidentMachine, incidentPage])

  // Desplazar una sola vez por acción, tras renderizar su destino.
  useEffect(() => {
    if (!scrollTarget) return
    const frame = window.requestAnimationFrame(() => {
      const target = document.getElementById(scrollTarget.id)
      if (!target) return
      const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
      target.scrollIntoView({ behavior: reducedMotion ? 'instant' : 'smooth', block: 'start' })
    })
    return () => window.cancelAnimationFrame(frame)
  }, [scrollTarget])

  function toggleMachineIncidents(uid: string) {
    const closing = incidentMachine === uid
    setIncidents(null)
    setIncidentPage(0)
    setIncidentMachine(closing ? null : uid)
    setScrollTarget({ id: closing ? 'admin-machine-row-' + uid : 'admin-incident-section' })
  }

  async function action(fn: () => Promise<void>, success: string) {
    if (busy) return
    setBusy(true); setError(''); setNotice('')
    try { await fn(); setNotice(success); setRevision(n => n + 1) }
    catch (e) { setError(e instanceof Error ? e.message : 'No se pudo completar la acción') }
    finally { setBusy(false) }
  }

  function createUser(e: FormEvent) {
    e.preventDefault()
    void action(async () => {
      await request('/api/users', 'POST', { ...uf, username: uf.username.trim(), displayName: uf.displayName.trim() })
      setUf(emptyUser); setUp(0)
    }, 'Cuenta creada correctamente.')
  }

  function saveMachine(e: FormEvent) {
    e.preventDefault()
    const { uid, ...fields } = mf
    const body = { ...fields, location: fields.location || null, installDate: fields.installDate || null, lastMaintenance: fields.lastMaintenance || null }
    void action(async () => {
      await request(editing ? '/api/machines/' + encodeURIComponent(uid) : '/api/machines',
        editing ? 'PUT' : 'POST', editing ? body : { uid, ...body })
      setMf(emptyMachine); setEditing(false); setMp(0)
    }, 'Ficha guardada correctamente.')
  }

  return <main className="admin-office">
    <nav className="admin-nav"><Link to="/">← Volver al panel principal</Link></nav>
    <header className="admin-header">
      <p className="admin-eyebrow">TÉCNICO EXPERTO · ÁREA DE GESTIÓN</p>
      <h1>Administración del sistema</h1>
      <p>Gestiona las cuentas de usuario, el inventario de maquinaria y el acceso a sus incidencias.</p>
    </header>
    {error && <p role="alert" className="admin-feedback admin-feedback--error">{error}</p>}
    {notice && <p role="status" className="admin-feedback admin-feedback--success">{notice}</p>}
    {!profile ? <p>Verificando permisos…</p> : profile.role !== 'ADMIN' ? <p>Acceso reservado a administradores.</p> : <>
      <div className="admin-tabs admin-navigation" aria-label="Secciones de administración">
        <button type="button" aria-pressed={tab === 'users'} onClick={() => { setTab('users'); setError('') }}>Usuarios</button>
        <button type="button" aria-pressed={tab === 'machines'} onClick={() => { setTab('machines'); setError('') }}>Máquinas e incidencias</button>
        <button className="admin-refresh" type="button" onClick={() => { setError(''); setRevision(n => n + 1) }}>Actualizar</button>
      </div>
      {tab === 'users' ? <>
        <section className="admin-section" aria-labelledby="admin-create-user">
        <h2 id="admin-create-user">Crear cuenta</h2>
        <p className="admin-description">Da de alta un operario, técnico o administrador. La contraseña debe tener al menos 12 caracteres.</p>
        <form className="admin-form" onSubmit={createUser}>
          <label>Usuario<input required pattern={"[a-zA-Z0-9._\\-]{3,50}"} value={uf.username} onChange={e => setUf({ ...uf, username: e.target.value })} /></label>
          <label>Nombre visible<input required maxLength={100} value={uf.displayName} onChange={e => setUf({ ...uf, displayName: e.target.value })} /></label>
          <label>Contraseña<input type="password" autoComplete="new-password" required minLength={12} maxLength={128} value={uf.password} onChange={e => setUf({ ...uf, password: e.target.value })} /></label>
          <label>Rol<select value={uf.role} onChange={e => setUf({ ...uf, role: e.target.value as Role })}>
            <option value="OPERARIO">Operario</option><option value="TECNICO">Técnico</option><option value="ADMIN">Administrador</option>
          </select></label>
          <div className="admin-form-actions"><button className="admin-primary" disabled={busy}>Crear usuario</button></div>
        </form>
        </section>
        <section className="admin-section" aria-labelledby="admin-user-list">
        <div className="admin-section-heading"><h2 id="admin-user-list">Usuarios registrados</h2>{users && <span className="admin-count">{users.totalElements} {users.totalElements === 1 ? 'cuenta' : 'cuentas'}</span>}</div>
        <p className="admin-description">Consulta las cuentas y controla su acceso al sistema.</p>
        <div className="admin-table admin-responsive-table admin-users-table"><table><thead><tr><th>Usuario</th><th>Nombre</th><th>Rol</th><th>Estado</th><th>Acciones</th></tr></thead>
          <tbody>{users?.content.map(u => <tr key={u.id}><td data-label="Usuario" className="admin-identifier"><span>{u.username}</span></td><td data-label="Nombre"><span>{u.displayName}</span></td><td data-label="Rol"><span className="admin-role">{u.role}</span></td><td data-label="Estado"><span className={u.enabled ? 'admin-state admin-state--active' : 'admin-state admin-state--inactive'}>{u.enabled ? 'Activo' : 'Desactivado'}</span></td><td data-label="Acciones" className="admin-action-cell">{u.id === profile.id ? <span className="admin-own-account">Tu cuenta</span> : <div className="admin-row-actions">
            <button className={u.enabled ? 'admin-deactivate' : 'admin-enable'} disabled={busy || u.id === profile.id} onClick={() => {
              if (u.enabled && !window.confirm('¿Desactivar esta cuenta?')) return
              void action(async () => { await request('/api/users/' + u.id + (u.enabled ? '/disable' : '/enable'), 'POST') }, 'Estado actualizado.')
            }}>{u.enabled ? 'Desactivar' : 'Activar'}</button>
            <button className="admin-danger" disabled={busy || u.id === profile.id} onClick={() => {
              if (!window.confirm('¿Eliminar definitivamente al usuario ' + u.username + '? No se puede deshacer. Si tiene historial asociado, se bloqueará.')) return
              void action(async () => { await request('/api/users/' + u.id, 'DELETE'); setUp(0) }, 'Usuario eliminado.')
            }}>Eliminar</button></div>}</td></tr>)}
          {!users?.content.length && <tr><td colSpan={5} className="admin-empty">{users ? 'No hay usuarios en esta página.' : 'Listado aún no disponible.'}</td></tr>}
          </tbody></table></div>
        {users && users.totalPages > 1 && <div className="admin-tabs admin-pagination"><button disabled={up === 0} onClick={() => setUp(n => n - 1)}>Anterior</button><span>Página {up + 1}</span><button disabled={!users || up + 1 >= users.totalPages} onClick={() => setUp(n => n + 1)}>Siguiente</button></div>}
        </section>
      </> : <>
        <section id="admin-machine-editor" className="admin-section admin-scroll-target" aria-labelledby="admin-machine-form">
        <h2 id="admin-machine-form">{editing ? 'Editar máquina' : 'Registrar máquina'}</h2>
        <p className="admin-description">Completa la ficha técnica. El UID identifica la máquina y su etiqueta QR.</p>
        <form className="admin-form" onSubmit={saveMachine}>
          <label>UID<input required pattern={"[A-Z0-9\\-]{3,32}"} disabled={editing} value={mf.uid} onChange={e => setMf({ ...mf, uid: e.target.value.toUpperCase() })} /></label>
          {(['name', 'model', 'manufacturer', 'location'] as const).map((key, i) => <label key={key}>{['Nombre', 'Modelo', 'Fabricante', 'Ubicación'][i]}<input required={key !== 'location'} maxLength={100} value={mf[key]} onChange={e => setMf({ ...mf, [key]: e.target.value })} /></label>)}
          <label>Instalación<input type="date" value={mf.installDate} onChange={e => setMf({ ...mf, installDate: e.target.value })} /></label>
          <label>Último mantenimiento<input type="date" value={mf.lastMaintenance} onChange={e => setMf({ ...mf, lastMaintenance: e.target.value })} /></label>
          <div className="admin-form-actions"><button className="admin-primary" disabled={busy}>Guardar máquina</button>
          {editing && <button type="button" onClick={() => { setEditing(false); setMf(emptyMachine) }}>Cancelar edición</button>}</div>
        </form>
        </section>
        <section className="admin-section" aria-labelledby="admin-machine-list">
        <div className="admin-section-heading"><h2 id="admin-machine-list">Inventario de maquinaria</h2>{machines && <span className="admin-count">{machines.totalElements} {machines.totalElements === 1 ? 'máquina' : 'máquinas'}</span>}</div>
        <p className="admin-description">Consulta las fichas, las incidencias y las etiquetas de cada equipo.</p>
        <ul className="admin-machine-list">
          {machines?.content.map(m => <li key={m.uid} id={'admin-machine-row-' + m.uid} className="admin-machine-card admin-scroll-target">
            <dl className="admin-machine-info">
              <div><dt>UID</dt><dd className="admin-machine-uid">{m.uid}</dd></div>
              <div><dt>Nombre</dt><dd>{m.name}</dd></div>
              <div><dt>Estado</dt><dd><span className={m.active ? 'admin-state admin-state--active' : 'admin-state admin-state--inactive'}>{m.active ? 'Activa' : 'Inactiva'}</span></dd></div>
            </dl>
            <div className="admin-machine-action-block">
              <p className="admin-machine-action-label">Acciones</p>
              <div className="admin-machine-actions">
            <button disabled={busy} onClick={() => { setEditing(true); setMf({ uid: m.uid, name: m.name, model: m.model ?? '', manufacturer: m.manufacturer ?? '', location: m.location ?? '', installDate: m.installDate ?? '', lastMaintenance: m.lastMaintenance ?? '' }); setScrollTarget({ id: 'admin-machine-editor' }) }}>Editar</button>
            <button className={m.active ? 'admin-deactivate' : 'admin-enable'} disabled={busy} onClick={() => {
              if (m.active && !window.confirm('¿Desactivar esta máquina?')) return
              void action(async () => { await request('/api/machines/' + encodeURIComponent(m.uid) + (m.active ? '/deactivate' : '/activate'), 'POST') }, 'Estado actualizado.')
            }}>{m.active ? 'Desactivar' : 'Activar'}</button>
            <button className="admin-danger" disabled={busy} onClick={() => {
              if (!window.confirm('¿Eliminar definitivamente la máquina ' + m.uid + '? No se puede deshacer. Si tiene incidencias o documentación, se bloqueará.')) return
              void action(async () => {
                await request('/api/machines/' + encodeURIComponent(m.uid), 'DELETE')
                if (incidentMachine === m.uid) { setIncidentMachine(null); setIncidents(null) }
                if (mf.uid === m.uid) { setMf(emptyMachine); setEditing(false) }
                setMp(0)
              }, 'Máquina eliminada.')
            }}>Eliminar</button>
            <button className="admin-machine-tool" type="button" aria-expanded={incidentMachine === m.uid} aria-controls={incidentMachine === m.uid ? 'admin-incident-section' : undefined} disabled={busy}
              onClick={() => toggleMachineIncidents(m.uid)}>{incidentMachine === m.uid ? 'Ocultar incidencias' : 'Gestionar incidencias'}</button>
            <Link className="admin-action-link admin-machine-tool" to={'/machines/' + encodeURIComponent(m.uid)}>Consultar ficha</Link>
            <Link className="admin-action-link admin-machine-tool" to={'/admin/machines/' + encodeURIComponent(m.uid) + '/qr'}>Generar o imprimir QR</Link>
              </div>
            </div>
          </li>)}
          {!machines?.content.length && <li className="admin-machine-empty">{machines ? 'No hay máquinas en esta página.' : 'Listado aún no disponible.'}</li>}
        </ul>
        {machines && machines.totalPages > 1 && <div className="admin-tabs admin-pagination"><button disabled={mp === 0} onClick={() => setMp(n => n - 1)}>Anterior</button><span>Página {mp + 1}</span><button disabled={!machines || mp + 1 >= machines.totalPages} onClick={() => setMp(n => n + 1)}>Siguiente</button></div>}
        </section>
        {incidentMachine && <section id="admin-incident-section" className="admin-section admin-scroll-target" aria-labelledby="admin-incident-list">
          <div className="admin-section-heading">
            <h2 id="admin-incident-list">Incidencias · {incidentMachine}</h2>
            <button type="button" onClick={() => toggleMachineIncidents(incidentMachine)}>Cerrar listado</button>
          </div>
          <p className="admin-description">Elimina registros erróneos o de prueba. Las incidencias cerradas y las resoluciones confirmadas están protegidas.</p>
          <div className="admin-table admin-responsive-table admin-incidents-table"><table><thead><tr><th>Descripción</th><th>Estado</th><th>Fecha</th><th>Acciones</th></tr></thead>
            <tbody>{incidents?.content.map(i => <tr key={i.id}>
              <td data-label="Descripción" className="admin-incident-description"><span>{i.symptomText}</span></td>
              <td data-label="Estado"><span className={'admin-state admin-incident-state admin-incident-state--' + i.status.toLowerCase()}>{i.status.replace('_', ' ')}</span></td>
              <td data-label="Fecha"><time className="admin-date" dateTime={i.openedAt}><span>{new Date(i.openedAt).toLocaleDateString('es-ES')}</span><span>{new Date(i.openedAt).toLocaleTimeString('es-ES')}</span></time></td>
              <td data-label="Acciones" className="admin-action-cell"><button className="admin-danger" disabled={busy || i.status === 'CERRADA'} onClick={() => {
                if (!window.confirm('¿Eliminar definitivamente esta incidencia, sus mensajes y todas sus participaciones? Esta acción no se puede deshacer.')) return
                void action(async () => { await request('/api/incidents/' + i.id, 'DELETE'); setIncidentPage(0) }, 'Incidencia eliminada.')
              }}>Eliminar incidencia</button></td>
            </tr>)}
            {!incidents?.content.length && <tr><td colSpan={4} className="admin-empty">{incidents ? 'No hay incidencias en esta página.' : 'Listado aún no disponible.'}</td></tr>}
            </tbody></table></div>
          {incidents && incidents.totalPages > 1 && <div className="admin-tabs admin-pagination"><button disabled={incidentPage === 0} onClick={() => setIncidentPage(n => n - 1)}>Anterior</button><span>Página {incidentPage + 1}</span><button disabled={!incidents || incidentPage + 1 >= incidents.totalPages} onClick={() => setIncidentPage(n => n + 1)}>Siguiente</button></div>}
        </section>}
      </>}
    </>}
  </main>
}
