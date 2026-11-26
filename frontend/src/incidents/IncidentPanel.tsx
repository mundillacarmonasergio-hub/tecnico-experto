import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { incidentRequest, type Incident, type IncidentMessage, type Page, type Participant } from './api'
import './IncidentPanel.css'

type Props = {
  uid: string
  accessToken: string
  onRefresh: () => Promise<string | null>
  active: boolean
}

export function IncidentPanel({ uid, accessToken, onRefresh, active }: Props) {
  const [privileged, setPrivileged] = useState(false)
  const [actorId, setActorId] = useState<string | null>(null)
  const [history, setHistory] = useState<Incident[]>([])
  const [closedHistory, setClosedHistory] = useState<Page<Incident> | null>(null)
  const [fromDate, setFromDate] = useState('')
  const [toDate, setToDate] = useState('')
  const [historyPage, setHistoryPage] = useState(0)
  const [historyError, setHistoryError] = useState('')
  const invalidDates = Boolean(fromDate && toDate && fromDate > toDate)
  const [open, setOpen] = useState<Incident[]>([])
  const [openTotal, setOpenTotal] = useState<number | null>(null)
  const [selected, setSelected] = useState<string | null>(null)
  const [symptom, setSymptom] = useState('')
  const [askIncident, setAskIncident] = useState<string | null>(null)
  const creating = useRef(false)
  const dismissQuestion = useCallback(() => setAskIncident(null), [])
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [revision, setRevision] = useState(0)
  const [more, setMore] = useState(false)
  const request = useCallback(<T,>(path: string, method: 'GET' | 'POST' = 'GET', body?: object) =>
    incidentRequest<T>(path, accessToken, onRefresh, method, body), [accessToken, onRefresh])
  const base = '/api/machines/' + encodeURIComponent(uid) + '/incidents'

  useEffect(() => {
    let cancelled = false
    void (async () => {
      try {
        const [profile, past, current] = await Promise.all([
          request<{ id: string; role: string }>('/api/users/me'),
          request<Page<Incident>>(base + '?size=50'),
          active ? request<Page<Incident>>(base + '/active?size=50') : Promise.resolve(null),
        ])
        if (!cancelled) {
          setActorId(profile.id)
          setPrivileged(profile.role === 'ADMIN' || profile.role === 'TECNICO')
          setHistory(past.content)
          setOpen(current?.content ?? [])
          setOpenTotal(current?.totalElements ?? 0)
          setMore(active ? (current?.totalPages ?? 0) > 1 : past.totalPages > 1)
        }
      } catch (e) { if (!cancelled) setError(e instanceof Error ? e.message : 'Error de conexión') }
    })()
    return () => { cancelled = true }
  }, [request, base, active, revision])

  useEffect(() => {
    if (invalidDates) return
    let cancelled = false
    const query = new URLSearchParams({ page: String(historyPage), size: '10' })
    if (fromDate) query.set('from', fromDate)
    if (toDate) query.set('to', toDate)
    void request<Page<Incident>>(base + '/history?' + query.toString()).then(result => {
      if (cancelled) return
      if (historyPage > 0 && historyPage >= result.totalPages) {
        setHistoryPage(Math.max(0, result.totalPages - 1))
        return
      }
      setClosedHistory(result); setHistoryError('')
    }).catch(e => {
      if (!cancelled) setHistoryError(e instanceof Error ? e.message : 'No se pudo consultar el historial')
    })
    return () => { cancelled = true }
  }, [request, base, revision, fromDate, toDate, invalidDates, historyPage])

  function changeDate(which: 'from' | 'to', value: string) {
    if (which === 'from') setFromDate(value)
    else setToDate(value)
    setHistoryPage(0); setClosedHistory(null); setHistoryError('')
  }

  function clearDates() {
    setFromDate(''); setToDate(''); setHistoryPage(0); setClosedHistory(null); setHistoryError('')
  }

  async function create(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (creating.current || busy || !active || !symptom.trim()) return
    creating.current = true
    setBusy(true); setError('')
    try {
      const item = await request<Incident>(base, 'POST', { symptomText: symptom.trim() })
      setHistory(previous => [item, ...previous.filter(i => i.id !== item.id)])
      setOpen(previous => [item, ...previous.filter(i => i.id !== item.id)])
      setOpenTotal(n => n === null ? null : n + 1)
      setSymptom(''); setSelected(item.id); setAskIncident(item.id); setRevision(v => v + 1)
    } catch (e) { setError(e instanceof Error ? e.message : 'No se pudo crear la incidencia') }
    finally { creating.current = false; setBusy(false) }
  }

  async function join(id: string) {
    if (busy) return
    setBusy(true); setError('')
    try {
      await request('/api/incidents/' + encodeURIComponent(id) + '/participants/join', 'POST', {})
      const item = await request<Incident>('/api/incidents/' + encodeURIComponent(id))
      setHistory(previous => [item, ...previous.filter(i => i.id !== item.id)])
      setSelected(id); setRevision(v => v + 1)
    } catch (e) { setError(e instanceof Error ? e.message : 'No se pudo incorporar') }
    finally { setBusy(false) }
  }

  useEffect(() => {
    const refresh = () => setRevision(v => v + 1)
    window.addEventListener('incident-participation-changed', refresh)
    const onVisible = () => { if (!document.hidden) refresh() }
    const timer = window.setInterval(onVisible, 5000)
    window.addEventListener('focus', onVisible)
    document.addEventListener('visibilitychange', onVisible)
    return () => {
      window.removeEventListener('incident-participation-changed', refresh)
      window.removeEventListener('focus', onVisible)
      document.removeEventListener('visibilitychange', onVisible)
      window.clearInterval(timer)
    }
  }, [])

  const visibleHistory = invalidDates ? [] : closedHistory?.content ?? []
  function renderIncident(i: Incident, canRead: boolean, historical = false) {
    const expanded = selected === i.id
    return <div className={"incident-entry" + (historical ? " incident-history-entry" : " incident-active-entry")} key={i.id}>
      <button className="incident-toggle" type="button" aria-expanded={expanded}
        disabled={busy} onClick={() => { setSelected(expanded ? null : i.id); setError('') }}>
        {historical ? <>
          <div className="incident-history-item-top">
            <span className={'incident-history-status ' + (i.productionConfirmedAt ? 'incident-history-status--resolved' : 'incident-history-status--unconfirmed')}>
              {i.productionConfirmedAt ? 'Producción confirmada' : 'Cerrada sin confirmar'}
            </span>
            {i.closedAt && <time dateTime={i.closedAt}>{new Date(i.closedAt).toLocaleDateString('es-ES', { day: '2-digit', month: 'short', year: 'numeric', timeZone: 'Europe/Madrid' })}</time>}
          </div>
          <strong className="incident-history-symptom">{i.symptomText}</strong>
          <span className="incident-history-meta">Apertura: {new Date(i.openedAt).toLocaleString('es-ES', { timeZone: 'Europe/Madrid' })}</span>
          {i.closedAt && <span className="incident-history-meta">Cierre: {new Date(i.closedAt).toLocaleString('es-ES', { timeZone: 'Europe/Madrid' })}</span>}
        </> : <>
          <div className="incident-active-item-top">
            <span className={'incident-active-status ' + (i.status === 'EN_CURSO' ? 'incident-active-status--working' : 'incident-active-status--open')}>
              {i.status === 'EN_CURSO' ? 'En curso' : i.status.replace('_', ' ')}
            </span>
            {canRead && <span className="incident-access-label">Chat disponible</span>}
          </div>
          <strong className="incident-active-symptom">{i.symptomText}</strong>
          <time className="incident-active-date" dateTime={i.openedAt}>Apertura · {new Date(i.openedAt).toLocaleString('es-ES')}</time>
          <span className="incident-active-hint">{expanded ? 'Ocultar detalles' : canRead ? 'Ver conversación y detalles' : 'Ver detalles e incorporarme'}</span>
        </>}
        <span className="incident-chevron" aria-hidden="true">{expanded ? '▴' : '▾'}</span>
      </button>
      {expanded && (canRead
        ? <IncidentConversation key={i.id} incident={i} request={request}
          machineActive={active} revision={revision} actorId={actorId} privileged={privileged}
          askOnOpen={askIncident === i.id} onDismissQuestion={dismissQuestion} />
        : <div className="incident-join"><p>Incorpórate para acceder al chat y registrar tu intervención.</p>
          <button className="incident-btn incident-btn--primary" type="button" disabled={busy} onClick={() => void join(i.id)}>Incorporarme</button></div>)}
    </div>
  }
  return <section className="incident-panel" aria-label="Incidencias y asistencia">
    {error && <p role="alert" className="incident-error">{error}</p>}
    {active && <>
      <section className="incident-create-card" aria-labelledby="incident-create-title">
        <div className="incident-create-heading">
          <div className="incident-create-icon" aria-hidden="true">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round"><path d="M12 5v14M5 12h14"/></svg>
          </div>
          <div>
            <h3 id="incident-create-title">Nueva incidencia</h3>
            <p>Registra una avería que todavía no esté en el listado.</p>
          </div>
        </div>
        <form className="incident-form incident-create-form" onSubmit={event => void create(event)}>
          <label htmlFor="incident-symptom">Descripción de la avería</label>
          <textarea id="incident-symptom" rows={3} maxLength={2000} required value={symptom}
            placeholder="¿Qué problema presenta la máquina?"
            onChange={event => setSymptom(event.target.value)} disabled={busy} />
          <button className="incident-btn incident-btn--primary incident-create-submit" type="submit" disabled={busy || !symptom.trim()}>
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true"><path d="M12 5v14M5 12h14"/></svg>
            {busy ? 'Procesando…' : 'Crear nueva incidencia'}
          </button>
        </form>
      </section>
      <section className="incident-active-card" aria-labelledby="incident-active-title">
        <header className="incident-active-header">
          <div className="incident-create-heading">
            <div className="incident-create-icon" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round"><path d="M3 12h4l3-7 4 14 3-7h4"/></svg></div>
            <div><h3 id="incident-active-title">Incidencias activas</h3><p>Incorpórate a una avería existente para colaborar.</p></div>
          </div>
          <span className="incident-sync-status"><i aria-hidden="true" />Actualización automática</span>
        </header>
        <div className="incident-active-summary">{openTotal === null ? 'Consultando incidencias…' : openTotal + (openTotal === 1 ? ' incidencia activa' : ' incidencias activas')}</div>
        {open.length === 0 && openTotal !== null && <div className="incident-history-empty">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><rect x="4" y="4" width="16" height="16" rx="4"/><path d="m8 12 3 3 5-6"/></svg>
          <strong>No hay incidencias activas</strong><p>Las nuevas averías aparecerán aquí.</p>
        </div>}
        <div className="incident-list">{open.map(i => renderIncident(i, privileged || history.some(h => h.id === i.id)))}</div>
        {more && <p className="incident-note">Se muestran hasta 50 incidencias activas.</p>}
      </section>
    </>}
    {!active && history.some(i => i.status !== 'CERRADA') && <>
      <h3>Incidencias pendientes de máquina inactiva</h3>
      <div className="incident-list">{history.filter(i => i.status !== 'CERRADA').map(i => renderIncident(i, true))}</div>
    </>}
    {!active && more && <p className="incident-note">Se muestran hasta 50 registros pendientes.</p>}
    <section className="incident-history-card" aria-labelledby="incident-history-title">
      <div className="incident-create-heading">
        <div className="incident-create-icon" aria-hidden="true">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round"><path d="M3 12a9 9 0 1 0 3-6.7L3 8M3 3v5h5M12 7v5l3 2"/></svg>
        </div>
        <div>
          <h3 id="incident-history-title">Historial de incidencias</h3>
          <p>Consulta las incidencias cerradas y sus conversaciones.</p>
        </div>
      </div>
      <div className="incident-history-filters">
        <p className="incident-history-filter-title">Filtrar por fecha de cierre</p>
        <div className="incident-history-filter-grid">
          <label>Desde<input type="date" value={fromDate} max={toDate || undefined} onChange={e => changeDate('from', e.target.value)} /></label>
          <label>Hasta<input type="date" value={toDate} min={fromDate || undefined} onChange={e => changeDate('to', e.target.value)} /></label>
          <button type="button" className="incident-btn incident-history-clear" disabled={!fromDate && !toDate} onClick={clearDates}>Limpiar filtros</button>
        </div>
      </div>
      {invalidDates ? <p className="incident-error" role="alert">La fecha inicial no puede ser posterior a la final.</p>
        : historyError ? <p className="incident-error" role="alert">{historyError}</p>
        : !closedHistory ? <p role="status" className="incident-history-summary">Cargando historial…</p>
        : <>
          <p className="incident-history-summary">{closedHistory.totalElements} {closedHistory.totalElements === 1 ? 'incidencia encontrada' : 'incidencias encontradas'}</p>
          <div className="incident-list">{visibleHistory.map(i => renderIncident(i, true, true))}</div>
          {visibleHistory.length === 0 && <div className="incident-history-empty">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" aria-hidden="true"><rect x="3" y="4" width="18" height="17" rx="3"/><path d="M7 2v4M17 2v4M3 10h18M9 15h6"/></svg>
            <strong>No hay incidencias en este intervalo</strong>
            <p>{fromDate || toDate ? 'Prueba con otras fechas o limpia los filtros.' : 'Las incidencias cerradas aparecerán aquí.'}</p>
          </div>}
          {closedHistory.totalPages > 1 && <nav className="incident-history-pagination" aria-label="Páginas del historial">
            <button type="button" className="incident-btn incident-history-clear" disabled={historyPage === 0} onClick={() => { setHistoryPage(p => p - 1); setClosedHistory(null) }}>Anterior</button>
            <span>Página {historyPage + 1} de {closedHistory.totalPages}</span>
            <button type="button" className="incident-btn incident-history-clear" disabled={historyPage + 1 >= closedHistory.totalPages} onClick={() => { setHistoryPage(p => p + 1); setClosedHistory(null) }}>Siguiente</button>
          </nav>}
        </>}
    </section>
  </section>
}

type Request = <T>(path: string, method?: 'GET' | 'POST', body?: object) => Promise<T>

type LinkedDowntime = { id: string; startedAt: string; endedAt: string | null }

function formatDowntime(seconds: number) {
  const hours = Math.floor(seconds / 3600)
  const minutes = Math.floor(seconds / 60) % 60
  return [hours, minutes, seconds % 60].map(n => String(n).padStart(2, '0')).join(':')
}

function IncidentConversation({ incident, request, machineActive, revision, actorId, privileged, askOnOpen, onDismissQuestion }: {
  incident: Incident; request: Request; machineActive: boolean; revision: number; actorId: string | null; privileged: boolean
  askOnOpen: boolean; onDismissQuestion: () => void
}) {
  const [downtime, setDowntime] = useState<LinkedDowntime | null>(null)
  const [clock, setClock] = useState(() => Date.now())
  const productionDialog = useRef<HTMLDialogElement>(null)
  const registering = useRef(false)
  const [downtimeError, setDowntimeError] = useState('')
  const [participants, setParticipants] = useState<Participant[]>([])
  const [messages, setMessages] = useState<IncidentMessage[]>([])
  const messageViewport = useRef<HTMLDivElement>(null)
  const followMessages = useRef(true)
  const sending = useRef(false)
  const [status, setStatus] = useState(incident.status)
  const [production, setProduction] = useState(incident.productionConfirmedAt)
  const [productionNote, setProductionNote] = useState(incident.productionConfirmationNote)
  const [showConfirmation, setShowConfirmation] = useState(false)
  const [note, setNote] = useState('')
  const [closureReason, setClosureReason] = useState(incident.closureReason)
  const [messageText, setMessageText] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [ready, setReady] = useState(false)
  const [reload, setReload] = useState(0)
  const [more, setMore] = useState(false)
  const base = '/api/incidents/' + encodeURIComponent(incident.id)

  useEffect(() => {
    let cancelled = false
    void (async () => {
      try {
        const detail = await request<Incident>(base)
        const people = await request<Participant[]>(base + '/participants')
        const linked = await request<LinkedDowntime | undefined>(base + '/downtime')
        const first = await request<Page<IncidentMessage>>(base + '/messages?size=50')
        const last = first.totalPages > 1
          ? await request<Page<IncidentMessage>>(base + '/messages?size=50&page=' + (first.totalPages - 1)) : first
        if (!cancelled) {
          setDowntime(linked ?? null); setClock(Date.now())
          setProduction(detail.productionConfirmedAt); setProductionNote(detail.productionConfirmationNote); setStatus(detail.status); setClosureReason(detail.closureReason); setParticipants(people); setMessages(last.content)
          setMore(first.totalPages > 1); setReady(true)
        }
      } catch (e) {
        if (!cancelled) { setReady(false); setError(e instanceof Error ? e.message : 'Error de conexión') }
      }
    })()
    return () => { cancelled = true }
  }, [base, request, revision, reload])

  const latestMessageId = messages.at(-1)?.id
  useEffect(() => {
    const viewport = messageViewport.current
    if (viewport && followMessages.current) viewport.scrollTop = viewport.scrollHeight
  }, [latestMessageId, messages.length])

  const own = participants.find(p => p.own)
  const canAct = ready && machineActive && status !== 'CERRADA'
  const canRegisterDowntime = canAct && Boolean(own || privileged) && (!downtime || downtime.endedAt !== null)
  useEffect(() => {
    if (!downtime || downtime.endedAt) return
    const timer = window.setInterval(() => setClock(Date.now()), 1000)
    return () => window.clearInterval(timer)
  }, [downtime])

  useEffect(() => {
    if (askOnOpen && canRegisterDowntime && !productionDialog.current?.open) {
      productionDialog.current?.showModal()
    }
  }, [askOnOpen, canRegisterDowntime])

  function dismissDowntimeQuestion() {
    productionDialog.current?.close()
    onDismissQuestion()
  }

  async function registerDowntime() {
    if (registering.current || busy || !canRegisterDowntime) return
    registering.current = true
    setBusy(true); setDowntimeError('')
    try {
      const row = await request<LinkedDowntime>(base + '/downtime', 'POST', {})
      setDowntime(row); setClock(Date.now()); dismissDowntimeQuestion()
      window.dispatchEvent(new Event('machine-downtime-changed'))
    } catch (e) { setDowntimeError(e instanceof Error ? e.message : 'No se pudo registrar la parada') }
    finally { registering.current = false; setBusy(false) }
  }
  async function action(path: string, body: object = {}, sent = false) {
    if (busy || sending.current) return
    if (sent) sending.current = true
    setBusy(true); setError('')
    try {
      await request(base + path, 'POST', body)
      if (sent) { followMessages.current = true; setMessageText('') }
      if (path.startsWith('/participants/')) window.dispatchEvent(new Event('incident-participation-changed'))
    } catch (e) { setError(e instanceof Error ? e.message : 'No se pudo completar la acción') }
    finally { sending.current = false; setReady(false); setReload(v => v + 1); setBusy(false) }
  }
  const canConfirm = ready && machineActive && !production && (
    (status !== 'CERRADA' && (own || privileged)) ||
    (status === 'CERRADA' && (closureReason === 'INACTIVIDAD' || closureReason === 'SIN_PARTICIPANTES'))
  )
  async function confirmProduction(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy || !canConfirm || !note.trim()) return
    setBusy(true); setError('')
    try {
      const detail = await request<Incident>(base + '/confirm-production', 'POST', { note: note.trim() })
      setProduction(detail.productionConfirmedAt); setProductionNote(detail.productionConfirmationNote)
      setStatus(detail.status); setClosureReason(detail.closureReason)
      setShowConfirmation(false); setNote('')
      window.dispatchEvent(new Event('incident-participation-changed'))
      window.dispatchEvent(new Event('machine-downtime-changed'))
    } catch (e) { setError(e instanceof Error ? e.message : 'No se pudo confirmar la reparación') }
    finally { setBusy(false); setReload(v => v + 1) }
  }
  function send(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (canAct && own && messageText.trim()) void action('/messages', { content: messageText.trim() }, true)
  }

  return <div className="incident-chat">
    <div className="incident-detail-heading">
      <div><h3>Detalles de la incidencia</h3><p className="incident-description">{incident.symptomText}</p></div>
      <span className={'incident-active-status ' + (status === 'CERRADA' ? 'incident-detail-status--closed' : status === 'EN_CURSO' ? 'incident-active-status--working' : 'incident-active-status--open')}>{status.replace('_', ' ')}</span>
    </div>
    {!production && status === 'CERRADA' && (closureReason === 'INACTIVIDAD' || closureReason === 'SIN_PARTICIPANTES') && <p className="incident-note">Cerrada sin resolución confirmada. No se ha confirmado la vuelta a producción.</p>}
    {error && <p role="alert" className="incident-error">{error}</p>}
    {!ready && <p role="status" className="incident-loading-label">Actualizando información…</p>}
    <section className="incident-team-card" aria-label="Participantes activos">
      <header className="incident-team-header">
        <div className="incident-create-heading"><div className="incident-create-icon" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round"><circle cx="9" cy="8" r="3"/><path d="M3 20v-2a6 6 0 0 1 12 0v2M17 5a3 3 0 0 1 0 6M21 20v-2a6 6 0 0 0-4-5"/></svg></div><div><h4>Equipo de intervención</h4><p>{participants.length} {participants.length === 1 ? 'participante activo' : 'participantes activos'}</p></div></div>
      </header>
      <ul className="incident-people">{participants.map(p => <li key={p.id}>
        <div className="incident-person-avatar" aria-hidden="true">{(p.displayName ?? 'Usuario').trim().split(/\s+/).slice(0, 2).map(n => n.charAt(0)).join('').toUpperCase() || 'U'}</div>
        <div className="incident-person-info"><strong>{p.displayName ?? 'Usuario'}{p.own ? ' (tú)' : ''}</strong>
          <span>Desde {new Date(p.joinedAt).toLocaleString('es-ES')}</span></div>
      </li>)}</ul>
      {ready && participants.length === 0 && <p className="incident-team-empty">No hay participantes activos.</p>}
      {canAct && <div className="incident-actions">
        {!own ? <button className="incident-btn incident-btn--primary" type="button" disabled={busy} onClick={() => void action('/participants/join')}>Incorporarme</button> :
          <button className="incident-btn incident-btn--leave" type="button" disabled={busy} onClick={() => void action('/participants/' + own.id + '/leave')}>Finalizar mi participación</button>}
      </div>}
    </section>
    <section className="incident-messenger" aria-labelledby="incident-messenger-title">
      <header className="incident-messenger-header">
        <div className="incident-messenger-avatar" aria-hidden="true">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round"><path d="M21 11.5a8.5 8.5 0 0 1-8.5 8.5H5l1.5-3.8A8.5 8.5 0 1 1 21 11.5Z"/><path d="M8 11.5h.01M12 11.5h.01M16 11.5h.01" strokeWidth="2.5"/></svg>
        </div>
        <div className="incident-messenger-heading">
          <h4 id="incident-messenger-title">Chat de la incidencia</h4>
          <p>{participants.length} {participants.length === 1 ? 'participante activo' : 'participantes activos'}</p>
        </div>
        <button className="incident-messenger-refresh" type="button" aria-label="Actualizar mensajes" title="Actualizar mensajes"
          disabled={busy} onClick={() => { setError(''); setReload(v => v + 1) }}>
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M20 7v5h-5M4 17v-5h5"/><path d="M5.5 9a7 7 0 0 1 12-3l2.5 6M4 12l2.5 6a7 7 0 0 0 12-3"/></svg>
        </button>
      </header>
      <div className="incident-message-viewport" ref={messageViewport} role="log" aria-label="Mensajes de la incidencia"
        onScroll={event => { const v = event.currentTarget; followMessages.current = v.scrollHeight - v.scrollTop - v.clientHeight < 80 }}>
        {more && <p className="incident-messenger-info">Mostrando los mensajes más recientes.</p>}
        {messages.length === 0 ? <div className="incident-messenger-empty">
          <svg viewBox="0 0 48 48" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M40 23a16 16 0 0 1-16 16H9l3-8A16 16 0 1 1 40 23Z"/><path d="M16 23h.01M24 23h.01M32 23h.01" strokeWidth="3"/></svg>
          <strong>{ready ? 'Aún no hay mensajes' : 'Cargando conversación…'}</strong>
          {ready && <p>Comparte tus observaciones y avances con el equipo.</p>}
        </div> : <ol className="incident-messages">{messages.map((m, index) => {
          const isOwn = m.role === 'USER' && actorId !== null && m.authorId === actorId
          const label = m.role === 'USER' ? (isOwn ? 'Tú' : m.authorDisplayName ?? 'Autor desconocido')
            : m.role === 'ASSISTANT' ? 'Asistente (simulación)' : 'Sistema'
          const date = new Date(m.createdAt)
          const day = date.toLocaleDateString('es-ES', { day: 'numeric', month: 'long', year: 'numeric' })
          const previousDay = index > 0 ? new Date(messages[index - 1].createdAt).toLocaleDateString('es-ES', { day: 'numeric', month: 'long', year: 'numeric' }) : null
          return <li key={m.id} className="incident-message-row">
            {day !== previousDay && <div className="incident-message-day"><span>{day}</span></div>}
            <div className={'incident-bubble ' + (isOwn ? 'incident-message-own' : m.role === 'USER' ? (m.authorId ? 'incident-message-other' : 'incident-message-unknown') : m.role === 'ASSISTANT' ? 'incident-message-assistant' : 'incident-message-system')}>
              <strong>{label}</strong>
              <p>{m.content}</p>
              <time dateTime={m.createdAt} title={date.toLocaleString('es-ES')}>{date.toLocaleTimeString('es-ES', { hour: '2-digit', minute: '2-digit' })}</time>
            </div>
          </li>
        })}</ol>}
      </div>
      {machineActive && status !== 'CERRADA' && own ? <form className="incident-messenger-composer" onSubmit={send}>
        <textarea aria-label="Nuevo mensaje" placeholder="Escribe un mensaje…" rows={1} maxLength={8000} required value={messageText}
          onChange={event => setMessageText(event.target.value)}
          onKeyDown={event => {
            if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
              event.preventDefault()
              if (canAct && !busy && messageText.trim()) void action('/messages', { content: messageText.trim() }, true)
            }
          }} />
        <button className="incident-messenger-send" type="submit" aria-label="Enviar mensaje" title="Enviar mensaje"
          disabled={busy || !ready || !messageText.trim()}>
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="m22 2-7 20-4-9-9-4 20-7Z"/><path d="M22 2 11 13"/></svg>
        </button>
      </form> : <div className="incident-messenger-readonly">Modo lectura · Incorpórate a una incidencia abierta para escribir.</div>}
    </section>
    <div className="incident-chat-controls">
    <div className="incident-downtime">
      <h4>Parada de producción</h4>
      {downtime ? <>
        <p>{downtime.endedAt ? 'Parada finalizada' : 'Parada activa'}</p>
        <div className={'incident-downtime-clock' + (downtime.endedAt ? ' incident-downtime-clock--ended' : '')}>
          {formatDowntime(Math.max(0, Math.floor(((downtime.endedAt ? Date.parse(downtime.endedAt) : clock) - Date.parse(downtime.startedAt)) / 1000)))}
        </div>
        <p>Inicio: {new Date(downtime.startedAt).toLocaleString('es-ES')}</p>
        {downtime.endedAt && <p>Fin: {new Date(downtime.endedAt).toLocaleString('es-ES')}</p>}
      </> : <p>No hay una parada vinculada a esta incidencia.</p>}
      {canRegisterDowntime && <button className="incident-btn incident-btn--primary" type="button" disabled={busy}
        onClick={() => { setDowntimeError(''); productionDialog.current?.showModal() }}>Registrar parada de producción</button>}
      <dialog ref={productionDialog} className="incident-production-dialog" aria-labelledby="incident-production-dialog-title"
        onCancel={event => { if (registering.current) event.preventDefault(); else onDismissQuestion() }}>
        <h2 id="incident-production-dialog-title">¿La máquina ha dejado de producir por esta avería?</h2>
        <p>Se registrará una parada desde este momento o se vinculará la que ya esté activa.</p>
        {downtimeError && <p role="alert" className="incident-error">{downtimeError}</p>}
        <div className="incident-production-dialog-actions">
          <button className="incident-btn incident-btn--primary" type="button" disabled={busy || !canRegisterDowntime} onClick={() => void registerDowntime()}>Sí, está parada</button>
          <button className="incident-btn incident-btn--primary" type="button" disabled={busy} onClick={dismissDowntimeQuestion}>No, sigue produciendo</button>
          <button className="incident-btn incident-production-dialog-cancel" type="button" disabled={busy} onClick={dismissDowntimeQuestion}>Cancelar</button>
        </div>
      </dialog>
    </div>
    {production && <div className="incident-production-confirmed"><strong>Vuelta a producción confirmada</strong><p>{new Date(production).toLocaleString('es-ES')}</p><p>{productionNote}</p></div>}
    {canConfirm && <div className="incident-production">
      <button className="incident-btn incident-btn--success" type="button" disabled={busy} aria-expanded={showConfirmation} onClick={() => setShowConfirmation(v => !v)}>Confirmar reparación y vuelta a producción</button>
      {showConfirmation && <form className="incident-form" onSubmit={confirmProduction}>
        <label htmlFor="production-note">Describe la intervención realizada</label>
        <textarea id="production-note" required maxLength={4000} value={note} onChange={e => setNote(e.target.value)} />
        <p>Confirma únicamente si has comprobado que la máquina puede volver a producción de forma segura. Esta acción finalizará todas las participaciones de la incidencia y, si existe, su parada activa vinculada.</p>
        <button className="incident-btn incident-btn--primary" disabled={busy || !note.trim()} type="submit">Confirmar vuelta a producción</button>
      </form>}
    </div>}
    </div>
    <p className="incident-note">Las respuestas simuladas no son instrucciones técnicas.</p>
  </div>
}
