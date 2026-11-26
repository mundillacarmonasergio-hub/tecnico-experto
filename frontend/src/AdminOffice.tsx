import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import type { Machine } from './machines/api'
import { DowntimeHistory } from './machines/DowntimeHistory'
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
  const [userSearch, setUserSearch] = useState('')
  const [userRole, setUserRole] = useState<Role | ''>('')
  const [userEnabled, setUserEnabled] = useState<'' | 'true' | 'false'>('')
  const userFiltersActive = Boolean(userSearch.trim() || userRole || userEnabled)
  const [machines, setMachines] = useState<Page<Machine> | null>(null)
  const [up, setUp] = useState(0)
  const [mp, setMp] = useState(0)
  const [incidentMachine, setIncidentMachine] = useState<string | null>(null)
  const [downtimeMachine, setDowntimeMachine] = useState<string | null>(null)
  const [scrollTarget, setScrollTarget] = useState<{ id: string } | null>(null)
  const [incidentPage, setIncidentPage] = useState(0)
  const [incidents, setIncidents] = useState<Page<Incident> | null>(null)
  const [searchParams] = useSearchParams()
  const [tab, setTab] = useState<'users' | 'machines'>(() => searchParams.get('tab') === 'machines' ? 'machines' : 'users')
  const [uf, setUf] = useState(emptyUser)
  const [usernameTouched, setUsernameTouched] = useState(false)
  const [displayNameTouched, setDisplayNameTouched] = useState(false)
  const [passwordTouched, setPasswordTouched] = useState(false)
  const usernameValid = /^[a-zA-Z0-9._-]{3,50}$/.test(uf.username)
  const displayNameValid = uf.displayName.trim().length >= 2 && uf.displayName.length <= 100
  const showUsernameError = (usernameTouched || uf.username.length > 0) && !usernameValid
  const showDisplayNameError = (displayNameTouched || uf.displayName.length > 0) && !displayNameValid
  const passwordValid = uf.password.length >= 12 && uf.password.length <= 128 && Boolean(uf.password.trim())
  const showPasswordError = (passwordTouched || uf.password.length > 0) && !passwordValid
  const [mf, setMf] = useState(emptyMachine)
  const [editing, setEditing] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')
  const [revision, setRevision] = useState(0)
  const [syncError, setSyncError] = useState('')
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
    if (busy) return
    let cancelled = false
    let running = false
    async function sync() {
      if (cancelled || running) return
      running = true
      try {
        const me = await request<{ id: string; role: Role }>('/api/users/me')
        if (cancelled) return
        setProfile(me)
        if (me.role !== 'ADMIN') {
          setUsers(null); setMachines(null); setIncidents(null); setSyncError('')
          return
        }
        if (tab === 'users') {
          const params = new URLSearchParams({ size: '20', page: String(up) })
          if (userSearch.trim()) params.set('search', userSearch.trim())
          if (userRole) params.set('role', userRole)
          if (userEnabled) params.set('enabled', userEnabled)
          const data = await request<Page<User>>('/api/users?' + params.toString())
          if (!cancelled) {
            if (up > 0 && up >= data.totalPages) setUp(Math.max(0, data.totalPages - 1))
            else setUsers(data)
          }
        } else {
          const [data, rows] = await Promise.all([
            request<Page<Machine>>('/api/machines?size=20&page=' + mp),
            incidentMachine ? request<Page<Incident>>('/api/machines/' + encodeURIComponent(incidentMachine) + '/incidents?size=20&page=' + incidentPage) : Promise.resolve(null),
          ])
          if (!cancelled) {
            if (mp > 0 && mp >= data.totalPages) setMp(Math.max(0, data.totalPages - 1))
            else setMachines(data)
            if (rows && incidentPage > 0 && incidentPage >= rows.totalPages) setIncidentPage(Math.max(0, rows.totalPages - 1))
            else setIncidents(rows)
          }
        }
        if (!cancelled) setSyncError('')
      } catch (e) {
        if (!cancelled) setSyncError(e instanceof Error ? e.message : 'Error de conexión')
      } finally { running = false }
    }
    const syncVisible = () => { if (!document.hidden) void sync() }
    void sync()
    const timer = window.setInterval(syncVisible, 5000)
    window.addEventListener('focus', syncVisible)
    document.addEventListener('visibilitychange', syncVisible)
    return () => {
      cancelled = true
      window.clearInterval(timer)
      window.removeEventListener('focus', syncVisible)
      document.removeEventListener('visibilitychange', syncVisible)
    }
  }, [request, tab, up, mp, revision, incidentMachine, incidentPage, busy, userSearch, userRole, userEnabled])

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

  function resetUserPage() {
    setUp(0)
    setUsers(null)
  }

  function clearUserFilters() {
    setUserSearch(''); setUserRole(''); setUserEnabled('')
    resetUserPage()
  }

  function toggleDowntimeHistory(uid: string) {
    const closing = downtimeMachine === uid
    setIncidentMachine(null); setIncidents(null); setIncidentPage(0)
    setDowntimeMachine(closing ? null : uid)
    setScrollTarget({ id: closing ? 'admin-machine-row-' + uid : 'admin-downtime-section' })
  }

  function toggleMachineIncidents(uid: string) {
    setDowntimeMachine(null)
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
    if (!usernameValid || !displayNameValid || !passwordValid) {
      setUsernameTouched(true); setDisplayNameTouched(true); setPasswordTouched(true)
      return
    }
    void action(async () => {
      await request('/api/users', 'POST', { ...uf, username: uf.username.trim(), displayName: uf.displayName.trim() })
      setUf(emptyUser); setUsernameTouched(false); setDisplayNameTouched(false); setPasswordTouched(false); setUp(0)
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
      <h1>Administración del sistema</h1>
    </header>
    {error && <p role="alert" className="admin-feedback admin-feedback--error">{error}</p>}
    {syncError && <p role="status" className="admin-feedback admin-feedback--error">No se pudo sincronizar: {syncError}. Se volverá a intentar automáticamente.</p>}
    {notice && <p role="status" className="admin-feedback admin-feedback--success">{notice}</p>}
    {!profile ? <p>Verificando permisos…</p> : profile.role !== 'ADMIN' ? <p>Acceso reservado a administradores.</p> : <>
      <div className="admin-tabs admin-navigation" aria-label="Secciones de administración">
        <button type="button" aria-pressed={tab === 'users'} onClick={() => { setTab('users'); setError('') }}>Usuarios</button>
        <button type="button" aria-pressed={tab === 'machines'} onClick={() => { setTab('machines'); setError('') }}>Máquinas e incidencias</button>
        <span className="admin-sync-indicator"><i aria-hidden="true" />{syncError ? 'Sincronización pendiente' : 'Actualización automática'}</span>
      </div>
      {tab === 'users' ? <>
        <section className="admin-section" aria-labelledby="admin-create-user">
        <h2 id="admin-create-user">Crear cuenta</h2>
        <form className="admin-form admin-create-user-form" onSubmit={createUser}>
          <div className="admin-password-field">
            <label htmlFor="admin-new-username">Usuario</label>
            <input id="admin-new-username" type="text" autoComplete="off" required minLength={3} maxLength={50}
              value={uf.username} aria-invalid={showUsernameError} aria-describedby={showUsernameError || usernameValid ? 'admin-username-feedback' : undefined}
              onBlur={() => setUsernameTouched(true)} onChange={e => setUf({ ...uf, username: e.target.value })} />
            {showUsernameError && <p id="admin-username-feedback" className="admin-password-error" role="status">
              {uf.username.length < 3 ? 'El usuario debe tener al menos 3 caracteres.' : 'Usa entre 3 y 50 caracteres: letras sin tildes, números, puntos, guiones o guiones bajos, sin espacios.'}
            </p>}
            {usernameValid && <p id="admin-username-feedback" className="admin-password-valid" role="status">✓ Formato de usuario válido</p>}
          </div>
          <div className="admin-password-field">
            <label htmlFor="admin-new-display-name">Nombre visible</label>
            <input id="admin-new-display-name" type="text" autoComplete="off" required minLength={2} maxLength={100}
              value={uf.displayName} aria-invalid={showDisplayNameError} aria-describedby={showDisplayNameError || displayNameValid ? 'admin-display-name-feedback' : undefined}
              onBlur={() => setDisplayNameTouched(true)} onChange={e => setUf({ ...uf, displayName: e.target.value })} />
            {showDisplayNameError && <p id="admin-display-name-feedback" className="admin-password-error" role="status">El nombre visible debe tener entre 2 y 100 caracteres, sin contar los espacios de los extremos.</p>}
            {displayNameValid && <p id="admin-display-name-feedback" className="admin-password-valid" role="status">✓ Nombre visible válido</p>}
          </div>
          <div className="admin-password-field">
            <label htmlFor="admin-new-password">Contraseña</label>
            <input id="admin-new-password" type="password" autoComplete="new-password" required minLength={12} maxLength={128}
              value={uf.password} aria-invalid={showPasswordError} aria-describedby={showPasswordError || passwordValid ? 'admin-password-feedback' : undefined}
              onBlur={() => setPasswordTouched(true)} onChange={e => setUf({ ...uf, password: e.target.value })} />
            {showPasswordError && <p id="admin-password-feedback" className="admin-password-error" role="status">
              {uf.password.length < 12 ? 'La contraseña debe tener al menos 12 caracteres.' : 'Introduce una contraseña válida (máximo 128 caracteres, no solo espacios).'}
            </p>}
            {passwordValid && <p id="admin-password-feedback" className="admin-password-valid" role="status">✓ Contraseña válida</p>}
          </div>
          <label>Rol<select value={uf.role} onChange={e => setUf({ ...uf, role: e.target.value as Role })}>
            <option value="OPERARIO">Operario</option><option value="TECNICO">Técnico</option><option value="ADMIN">Administrador</option>
          </select></label>
          <div className="admin-form-actions"><button className="admin-primary" disabled={busy || !usernameValid || !displayNameValid || !passwordValid}>Crear usuario</button></div>
        </form>
        </section>
        <section className="admin-section" aria-labelledby="admin-user-list">
        <div className="admin-section-heading"><h2 id="admin-user-list">Usuarios registrados</h2>{users && <span className="admin-count">{users.totalElements} {users.totalElements === 1 ? 'cuenta' : 'cuentas'}</span>}</div>
        <div className="admin-user-filters" role="group" aria-label="Filtrar usuarios">
          <div className="admin-user-filter-heading">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M4 7h16M7 12h10M10 17h4"/><circle cx="8" cy="7" r="1.5" fill="#182233"/><circle cx="15" cy="12" r="1.5" fill="#182233"/></svg>
            <strong>Filtrar usuarios</strong>
          </div>
          <div className="admin-user-filter-grid">
            <label className="admin-user-filter-search">Nombre o usuario
              <div className="admin-user-search-field">
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" aria-hidden="true"><circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/></svg>
                <input type="search" placeholder="Buscar usuario…" maxLength={100} value={userSearch} onChange={e => { setUserSearch(e.target.value); resetUserPage() }} />
              </div>
            </label>
            <label>Rol
              <select value={userRole} onChange={e => { setUserRole(e.target.value as Role | ''); resetUserPage() }}>
                <option value="">Todos los roles</option><option value="ADMIN">Administrador</option><option value="TECNICO">Técnico</option><option value="OPERARIO">Operario</option>
              </select>
            </label>
            <label>Estado
              <select value={userEnabled} onChange={e => { setUserEnabled(e.target.value as '' | 'true' | 'false'); resetUserPage() }}>
                <option value="">Todos los estados</option><option value="true">Activos</option><option value="false">Desactivados</option>
              </select>
            </label>
            <button type="button" className="admin-user-filter-clear" disabled={!userFiltersActive} onClick={clearUserFilters}>Limpiar filtros</button>
          </div>
        </div>
        {users && <p className="admin-user-filter-summary">{users.totalElements} {users.totalElements === 1 ? 'usuario encontrado' : 'usuarios encontrados'}</p>}
        <ul className="admin-user-list" aria-label="Usuarios registrados">
          {users?.content.map(u => <li className="admin-user-row" key={u.id}>
            <div className="admin-user-identity">
              <div className="admin-user-avatar" aria-hidden="true">{(u.displayName || u.username).trim().split(/\s+/).slice(0, 2).map(n => n.charAt(0)).join('').toUpperCase() || 'U'}</div>
              <div className="admin-user-name"><strong>{u.displayName}</strong><span>@{u.username}</span></div>
            </div>
            <div className="admin-user-tags">
              <span className="admin-role">{u.role === 'ADMIN' ? 'Administrador' : u.role === 'TECNICO' ? 'Técnico' : 'Operario'}</span>
              <span className={u.enabled ? 'admin-state admin-state--active' : 'admin-state admin-state--inactive'}>{u.enabled ? 'Activo' : 'Desactivado'}</span>
            </div>
            <div className="admin-user-actions">{u.id === profile.id ? <span className="admin-own-account">Tu cuenta</span> : <div className="admin-row-actions">
              <button className={u.enabled ? 'admin-deactivate' : 'admin-enable'} disabled={busy} onClick={() => {
                if (u.enabled && !window.confirm('¿Desactivar esta cuenta?')) return
                void action(async () => { await request('/api/users/' + u.id + (u.enabled ? '/disable' : '/enable'), 'POST') }, 'Estado actualizado.')
              }}>{u.enabled ? 'Desactivar' : 'Activar'}</button>
              <button className="admin-danger" disabled={busy} onClick={() => {
                if (!window.confirm('¿Eliminar definitivamente al usuario ' + u.username + '? No se puede deshacer. Si tiene historial asociado, se bloqueará.')) return
                void action(async () => { await request('/api/users/' + u.id, 'DELETE'); setUp(0) }, 'Usuario eliminado.')
              }}>Eliminar</button>
            </div>}</div>
          </li>)}
          {!users?.content.length && <li className="admin-user-empty">{users ? (userFiltersActive ? 'No hay usuarios que coincidan con los filtros.' : 'No hay usuarios en esta página.') : 'Cargando usuarios…'}</li>}
        </ul>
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
                if (downtimeMachine === m.uid) setDowntimeMachine(null)
                if (mf.uid === m.uid) { setMf(emptyMachine); setEditing(false) }
                setMp(0)
              }, 'Máquina eliminada.')
            }}>Eliminar</button>
            <button className="admin-machine-tool" type="button" aria-expanded={incidentMachine === m.uid} aria-controls={incidentMachine === m.uid ? 'admin-incident-section' : undefined} disabled={busy}
              onClick={() => toggleMachineIncidents(m.uid)}>{incidentMachine === m.uid ? 'Ocultar incidencias' : 'Gestionar incidencias'}</button>
            <button className="admin-machine-tool" type="button" aria-expanded={downtimeMachine === m.uid} aria-controls={downtimeMachine === m.uid ? 'admin-downtime-section' : undefined} disabled={busy}
              onClick={() => toggleDowntimeHistory(m.uid)}>{downtimeMachine === m.uid ? 'Ocultar paradas' : 'Historial de paradas'}</button>
            <Link className="admin-action-link admin-machine-tool" to={'/machines/' + encodeURIComponent(m.uid)}>Consultar ficha</Link>
            <Link className="admin-action-link admin-machine-tool" to={'/admin/machines/' + encodeURIComponent(m.uid) + '/qr'}>Generar o imprimir QR</Link>
              </div>
            </div>
          </li>)}
          {!machines?.content.length && <li className="admin-machine-empty">{machines ? 'No hay máquinas en esta página.' : 'Listado aún no disponible.'}</li>}
        </ul>
        {machines && machines.totalPages > 1 && <div className="admin-tabs admin-pagination"><button disabled={mp === 0} onClick={() => setMp(n => n - 1)}>Anterior</button><span>Página {mp + 1}</span><button disabled={!machines || mp + 1 >= machines.totalPages} onClick={() => setMp(n => n + 1)}>Siguiente</button></div>}
        </section>
        {downtimeMachine && <DowntimeHistory key={downtimeMachine} uid={downtimeMachine} request={request} onClose={() => toggleDowntimeHistory(downtimeMachine)} />}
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
