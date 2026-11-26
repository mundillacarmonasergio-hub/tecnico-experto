import { useEffect, useState } from 'react'
import type { Page } from '../incidents/api'
import './DowntimeHistory.css'

type Row = {
  downtime: { id: string; startedAt: string; endedAt: string | null; startNote: string | null; endNote: string | null }
  startedByName: string | null
  endedByName: string | null
  durationSeconds: number
  incidentIds: string[]
}
type Props = { uid: string; request: <T>(path: string) => Promise<T>; onClose: () => void }

function duration(seconds: number) {
  const hours = Math.floor(seconds / 3600)
  return [hours, Math.floor(seconds / 60) % 60, seconds % 60].map(n => String(n).padStart(2, '0')).join(':')
}
function date(value: string) {
  return new Date(value).toLocaleString('es-ES', { timeZone: 'Europe/Madrid' })
}

export function DowntimeHistory({ uid, request, onClose }: Props) {
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [page, setPage] = useState(0)
  const [data, setData] = useState<Page<Row> | null>(null)
  const [error, setError] = useState('')
  const invalid = Boolean(from && to && from > to)

  useEffect(() => {
    if (invalid) return
    let cancelled = false
    let running = false
    const query = new URLSearchParams({ page: String(page), size: '10' })
    if (from) query.set('from', from)
    if (to) query.set('to', to)
    async function load() {
      if (cancelled || running) return
      running = true
      try {
        const result = await request<Page<Row>>('/api/machines/' + encodeURIComponent(uid) + '/downtimes/history?' + query.toString())
        if (cancelled) return
        if (page > 0 && page >= result.totalPages) setPage(Math.max(0, result.totalPages - 1))
        else { setData(result); setError('') }
      } catch (e) {
        if (!cancelled) setError(e instanceof Error ? e.message : 'No se pudo consultar el historial de paradas')
      } finally { running = false }
    }
    const visible = () => { if (!document.hidden) void load() }
    void load()
    const timer = window.setInterval(visible, 5000)
    window.addEventListener('focus', visible)
    window.addEventListener('machine-downtime-changed', visible)
    document.addEventListener('visibilitychange', visible)
    return () => {
      cancelled = true
      window.clearInterval(timer)
      window.removeEventListener('focus', visible)
      window.removeEventListener('machine-downtime-changed', visible)
      document.removeEventListener('visibilitychange', visible)
    }
  }, [uid, request, from, to, page, invalid])

  function changeDate(which: 'from' | 'to', value: string) {
    if (which === 'from') setFrom(value)
    else setTo(value)
    setPage(0); setData(null); setError('')
  }

  return <section id="admin-downtime-section" className="admin-section admin-scroll-target downtime-history" aria-labelledby="admin-downtime-title">
    <div className="admin-section-heading">
      <h2 id="admin-downtime-title">Paradas de producción <span className="downtime-history-uid">{uid}</span></h2>
      <button type="button" onClick={onClose}>Cerrar listado</button>
    </div>
    <div className="admin-user-filters">
      <strong className="admin-user-filter-heading">Filtrar por fecha de inicio</strong>
      <div className="downtime-history-filters">
        <label>Desde<input type="date" value={from} max={to || undefined} onChange={e => changeDate('from', e.target.value)} /></label>
        <label>Hasta<input type="date" value={to} min={from || undefined} onChange={e => changeDate('to', e.target.value)} /></label>
        <button type="button" className="admin-user-filter-clear" disabled={!from && !to} onClick={() => { setFrom(''); setTo(''); setPage(0); setData(null); setError('') }}>Limpiar filtros</button>
      </div>
    </div>
    {invalid ? <p className="admin-feedback admin-feedback--error" role="alert">La fecha inicial no puede ser posterior a la final.</p>
      : <>
        {error && <p className="admin-feedback admin-feedback--error" role="status">{error}. Se volverá a intentar automáticamente.</p>}
        {!data && !error && <p className="admin-count" role="status">Cargando paradas…</p>}
        {data && <>
          <p className="admin-user-filter-summary">{data.totalElements} {data.totalElements === 1 ? 'parada encontrada' : 'paradas encontradas'}</p>
          <ul className="downtime-history-list">
            {data.content.map(row => <li key={row.downtime.id} className="downtime-history-row">
              <div className="downtime-history-top">
                <span className={'downtime-history-status ' + (row.downtime.endedAt ? 'downtime-history-ended' : 'downtime-history-active')}>{row.downtime.endedAt ? 'Finalizada' : 'En parada'}</span>
                <span className="downtime-history-duration" aria-label="Duración">{duration(row.durationSeconds)}</span>
              </div>
              <dl className="downtime-history-details">
                <div><dt>Inicio</dt><dd>{date(row.downtime.startedAt)}</dd><dd className="downtime-history-person">{row.startedByName ?? 'Usuario no disponible'}</dd></div>
                <div><dt>Fin</dt><dd>{row.downtime.endedAt ? date(row.downtime.endedAt) : 'Pendiente de vuelta a producción'}</dd>{row.endedByName && <dd className="downtime-history-person">{row.endedByName}</dd>}</div>
              </dl>
              {row.downtime.startNote && <div className="downtime-history-note"><span>Motivo</span><p>{row.downtime.startNote}</p></div>}
              {row.downtime.endNote && <div className="downtime-history-note"><span>Intervención</span><p>{row.downtime.endNote}</p></div>}
              <p className="admin-count">{row.incidentIds.length} {row.incidentIds.length === 1 ? 'incidencia vinculada' : 'incidencias vinculadas'}</p>
            </li>)}
            {!data.content.length && <li className="admin-user-empty">No hay paradas registradas en este intervalo.</li>}
          </ul>
          {data.totalPages > 1 && <nav className="admin-tabs admin-pagination" aria-label="Páginas de paradas">
            <button type="button" disabled={page === 0} onClick={() => { setPage(p => p - 1); setData(null) }}>Anterior</button>
            <span>Página {page + 1} de {data.totalPages}</span>
            <button type="button" disabled={page + 1 >= data.totalPages} onClick={() => { setPage(p => p + 1); setData(null) }}>Siguiente</button>
          </nav>}
        </>}
      </>}
  </section>
}
