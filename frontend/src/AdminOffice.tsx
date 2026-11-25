import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import type { Machine } from './machines/api'
import type { Page } from './incidents/api'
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
  const [tab, setTab] = useState<'users' | 'machines'>('users')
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
        }
      } catch (e) {
        if (!cancelled) setError(e instanceof Error ? e.message : 'Error de conexión')
      }
    })()
    return () => { cancelled = true }
  }, [request, tab, up, mp, revision])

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
    <nav><Link to="/">← Volver al panel principal</Link></nav>
    <h1>Back office · Administración</h1>
    {error && <p role="alert" className="error">{error}</p>}
    {notice && <p role="status">{notice}</p>}
    {!profile ? <p>Verificando permisos…</p> : profile.role !== 'ADMIN' ? <p>Acceso reservado a administradores.</p> : <>
      <div className="admin-tabs">
        <button type="button" aria-pressed={tab === 'users'} onClick={() => setTab('users')}>Usuarios</button>
        <button type="button" aria-pressed={tab === 'machines'} onClick={() => setTab('machines')}>Máquinas e incidencias</button>
        <button type="button" onClick={() => setRevision(n => n + 1)}>Actualizar</button>
      </div>
      {tab === 'users' ? <>
        <h2>Crear cuenta</h2>
        <form className="admin-form" onSubmit={createUser}>
          <label>Usuario<input required pattern={"[a-zA-Z0-9._\\-]{3,50}"} value={uf.username} onChange={e => setUf({ ...uf, username: e.target.value })} /></label>
          <label>Nombre visible<input required maxLength={100} value={uf.displayName} onChange={e => setUf({ ...uf, displayName: e.target.value })} /></label>
          <label>Contraseña<input type="password" autoComplete="new-password" required minLength={12} maxLength={128} value={uf.password} onChange={e => setUf({ ...uf, password: e.target.value })} /></label>
          <label>Rol<select value={uf.role} onChange={e => setUf({ ...uf, role: e.target.value as Role })}>
            <option value="OPERARIO">Operario</option><option value="TECNICO">Técnico</option><option value="ADMIN">Administrador</option>
          </select></label>
          <button disabled={busy}>Crear usuario</button>
        </form>
        <h2>Usuarios registrados</h2>
        <div className="admin-table"><table><thead><tr><th>Usuario</th><th>Nombre</th><th>Rol</th><th>Estado</th><th>Acciones</th></tr></thead>
          <tbody>{users?.content.map(u => <tr key={u.id}><td>{u.username}</td><td>{u.displayName}</td><td>{u.role}</td><td>{u.enabled ? 'Activo' : 'Desactivado'}</td><td>
            <button disabled={busy || u.id === profile.id} onClick={() => {
              if (u.enabled && !window.confirm('¿Desactivar esta cuenta?')) return
              void action(async () => { await request('/api/users/' + u.id + (u.enabled ? '/disable' : '/enable'), 'POST') }, 'Estado actualizado.')
            }}>{u.enabled ? 'Desactivar' : 'Activar'}</button></td></tr>)}</tbody></table></div>
        <div className="admin-tabs"><button disabled={up === 0} onClick={() => setUp(n => n - 1)}>Anterior</button><span>Página {up + 1}</span><button disabled={!users || up + 1 >= users.totalPages} onClick={() => setUp(n => n + 1)}>Siguiente</button></div>
      </> : <>
        <h2>{editing ? 'Editar máquina' : 'Registrar máquina'}</h2>
        <form className="admin-form" onSubmit={saveMachine}>
          <label>UID<input required pattern={"[A-Z0-9\\-]{3,32}"} disabled={editing} value={mf.uid} onChange={e => setMf({ ...mf, uid: e.target.value.toUpperCase() })} /></label>
          {(['name', 'model', 'manufacturer', 'location'] as const).map((key, i) => <label key={key}>{['Nombre', 'Modelo', 'Fabricante', 'Ubicación'][i]}<input required={key !== 'location'} maxLength={100} value={mf[key]} onChange={e => setMf({ ...mf, [key]: e.target.value })} /></label>)}
          <label>Instalación<input type="date" value={mf.installDate} onChange={e => setMf({ ...mf, installDate: e.target.value })} /></label>
          <label>Último mantenimiento<input type="date" value={mf.lastMaintenance} onChange={e => setMf({ ...mf, lastMaintenance: e.target.value })} /></label>
          <button disabled={busy}>Guardar máquina</button>
          {editing && <button type="button" onClick={() => { setEditing(false); setMf(emptyMachine) }}>Cancelar edición</button>}
        </form>
        <h2>Inventario de maquinaria</h2>
        <div className="admin-table"><table><thead><tr><th>UID</th><th>Nombre</th><th>Estado</th><th>Acciones</th></tr></thead>
          <tbody>{machines?.content.map(m => <tr key={m.uid}><td>{m.uid}</td><td>{m.name}</td><td>{m.active ? 'Activa' : 'Inactiva'}</td><td className="admin-actions">
            <button disabled={busy} onClick={() => { setEditing(true); setMf({ uid: m.uid, name: m.name, model: m.model ?? '', manufacturer: m.manufacturer ?? '', location: m.location ?? '', installDate: m.installDate ?? '', lastMaintenance: m.lastMaintenance ?? '' }) }}>Editar</button>
            <button disabled={busy} onClick={() => {
              if (m.active && !window.confirm('¿Desactivar esta máquina?')) return
              void action(async () => { await request('/api/machines/' + encodeURIComponent(m.uid) + (m.active ? '/deactivate' : '/activate'), 'POST') }, 'Estado actualizado.')
            }}>{m.active ? 'Desactivar' : 'Activar'}</button>
            <Link to={'/machines/' + encodeURIComponent(m.uid)}>Ficha e incidencias</Link>
            <Link to={'/admin/machines/' + encodeURIComponent(m.uid) + '/qr'}>QR</Link>
          </td></tr>)}</tbody></table></div>
        <div className="admin-tabs"><button disabled={mp === 0} onClick={() => setMp(n => n - 1)}>Anterior</button><span>Página {mp + 1}</span><button disabled={!machines || mp + 1 >= machines.totalPages} onClick={() => setMp(n => n + 1)}>Siguiente</button></div>
      </>}
    </>}
  </main>
}
