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
  const [open, setOpen] = useState<Incident[]>([])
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
        const profile = await request<{ id: string; role: string }>('/api/users/me')
        const past = await request<Page<Incident>>(base + '?size=50')
        const current = active ? await request<Page<Incident>>(base + '/active?size=50') : null
        if (!cancelled) {
          setActorId(profile.id)
          setPrivileged(profile.role === 'ADMIN' || profile.role === 'TECNICO')
          setHistory(past.content)
          setOpen(current?.content ?? [])
          setMore(past.totalPages > 1 || (current?.totalPages ?? 0) > 1)
        }
      } catch (e) { if (!cancelled) setError(e instanceof Error ? e.message : 'Error de conexión') }
    })()
    return () => { cancelled = true }
  }, [request, base, active, revision])

  async function create(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (creating.current || busy || !active || !symptom.trim()) return
    creating.current = true
    setBusy(true); setError('')
    try {
      const item = await request<Incident>(base, 'POST', { symptomText: symptom.trim() })
      setHistory(previous => [item, ...previous.filter(i => i.id !== item.id)])
      setOpen(previous => [item, ...previous.filter(i => i.id !== item.id)])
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
    const timer = window.setInterval(refresh, 15000)
    return () => { window.removeEventListener('incident-participation-changed', refresh); window.clearInterval(timer) }
  }, [])

  const visibleHistory = history.filter(i => !open.some(o => o.id === i.id))
  function renderIncident(i: Incident, canRead: boolean) {
    const expanded = selected === i.id
    return <div className="incident-entry" key={i.id}>
      <button className="incident-toggle" type="button" aria-expanded={expanded}
        disabled={busy} onClick={() => { setSelected(expanded ? null : i.id); setError('') }}>
        <strong>{i.status.replace('_', ' ')} · {new Date(i.openedAt).toLocaleString('es-ES')}</strong>
        <span>{i.symptomText}</span>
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
  return <section className="incident-panel" aria-labelledby="incident-title">
    <h2 id="incident-title">Incidencias y asistencia</h2>
    {error && <p role="alert" className="incident-error">{error}</p>}
    <button className="incident-btn incident-btn--refresh" type="button" disabled={busy} onClick={() => { setError(''); setRevision(v => v + 1) }}>Actualizar incidencias</button>
    {active && <>
      <h3>Incidencias activas de la máquina</h3>
      <p className="incident-list-intro">Si la avería ya está registrada, incorpórate en lugar de crear otra.</p>
      {open.length === 0 && <p>No hay incidencias activas en el listado.</p>}
      <div className="incident-list">{open.map(i => renderIncident(i, history.some(h => h.id === i.id)))}</div>
      <form className="incident-form" onSubmit={event => void create(event)}>
        <label htmlFor="incident-symptom">Describir una avería diferente</label>
        <textarea id="incident-symptom" rows={3} maxLength={2000} required value={symptom}
          onChange={event => setSymptom(event.target.value)} />
        <button className="incident-btn incident-btn--primary" type="submit" disabled={busy}>Registrar nueva incidencia</button>
      </form>
    </>}
    <h3>Otras incidencias visibles</h3>
    <div className="incident-list">{visibleHistory.map(i => renderIncident(i, true))}</div>
    {visibleHistory.length === 0 && <p>No hay otras incidencias visibles.</p>}
    {more && <p className="incident-note">Se muestran hasta 50 incidencias por listado.</p>}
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
    if (busy) return
    setBusy(true); setError('')
    try {
      await request(base + path, 'POST', body)
      if (sent) setMessageText('')
    } catch (e) { setError(e instanceof Error ? e.message : 'No se pudo completar la acción') }
    finally { setReady(false); setReload(v => v + 1); setBusy(false) }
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
    <h3>Conversación compartida</h3>
    <p className="incident-description">{incident.symptomText}</p>
    <p className="incident-current-status">ESTADO: <strong>{status.replace('_', ' ')}</strong></p>
    {!production && status === 'CERRADA' && (closureReason === 'INACTIVIDAD' || closureReason === 'SIN_PARTICIPANTES') && <p className="incident-note">Cerrada sin resolución confirmada. No se ha confirmado la vuelta a producción.</p>}
    {error && <p role="alert" className="incident-error">{error}</p>}
    <button className="incident-btn incident-btn--refresh" type="button" disabled={busy} onClick={() => { setError(''); setReload(v => v + 1) }}>Actualizar conversación</button>
    {!ready && <p role="status">Información pendiente de actualización.</p>}
    <h4 className="incident-people-title">Participantes activos ({participants.length})</h4>
    <ul className="incident-people">{participants.map(p => <li key={p.id}>
      <strong>{p.displayName ?? 'Usuario'}</strong>{p.own ? ' (tú)' : ''}
      <span> Desde {new Date(p.joinedAt).toLocaleString('es-ES')}</span>
    </li>)}</ul>
    {canAct && <div className="incident-actions">
      {!own ? <button className="incident-btn incident-btn--primary" type="button" disabled={busy} onClick={() => void action('/participants/join')}>Incorporarme</button> : <>
        <button className="incident-btn incident-btn--leave" type="button" disabled={busy} onClick={() => void action('/participants/' + own.id + '/leave')}>Finalizar mi participación</button>
      </>}
    </div>}
    {more && <p className="incident-note">Mostrando la última página de mensajes.</p>}
    <h4 className="incident-messages-title">Mensajes de la incidencia</h4>
    <ol className="incident-messages">{messages.map(m => {
      const isOwn = m.role === 'USER' && actorId !== null && m.authorId === actorId
      const label = m.role === 'USER' ? (isOwn ? 'Tú · ' + (m.authorDisplayName ?? 'Usuario') : m.authorDisplayName ?? 'Autor desconocido')
        : m.role === 'ASSISTANT' ? 'Asistente (simulación)' : 'Sistema'
      return <li key={m.id} className={isOwn ? 'incident-message-own' : m.role === 'USER' ? (m.authorId ? 'incident-message-other' : 'incident-message-unknown') : 'incident-message-system'}>
        <strong>{label}</strong>
        <small> · {new Date(m.createdAt).toLocaleString('es-ES')}</small><p>{m.content}</p>
      </li>
    })}</ol>
    {messages.length === 0 && <p>Aún no hay mensajes.</p>}
    {canAct && own ? <form className="incident-form" onSubmit={send}>
      <label htmlFor="incident-message">Nuevo mensaje</label>
      <textarea id="incident-message" rows={3} maxLength={8000} required value={messageText}
        onChange={event => setMessageText(event.target.value)} />
      <button className="incident-btn incident-btn--primary" type="submit" disabled={busy}>Enviar mensaje</button>
    </form> : <p>Modo lectura. Para escribir necesitas una participación activa en una incidencia abierta.</p>}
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
