import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { incidentRequest, type Incident, type IncidentMessage, type Page, type Participant } from './api'
import './IncidentPanel.css'

type Props = {
  uid: string
  accessToken: string
  onRefresh: () => Promise<string | null>
  active: boolean
}

export function IncidentPanel({ uid, accessToken, onRefresh, active }: Props) {
  const [history, setHistory] = useState<Incident[]>([])
  const [open, setOpen] = useState<Incident[]>([])
  const [selected, setSelected] = useState<string | null>(null)
  const [symptom, setSymptom] = useState('')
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
        const past = await request<Page<Incident>>(base + '?size=50')
        const current = active ? await request<Page<Incident>>(base + '/active?size=50') : null
        if (!cancelled) {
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
    if (busy || !symptom.trim()) return
    setBusy(true); setError('')
    try {
      const item = await request<Incident>(base, 'POST', { symptomText: symptom.trim() })
      setHistory(previous => [item, ...previous.filter(i => i.id !== item.id)])
      setSymptom(''); setSelected(item.id); setRevision(v => v + 1)
    } catch (e) { setError(e instanceof Error ? e.message : 'No se pudo crear la incidencia') }
    finally { setBusy(false) }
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

  const chosen = history.find(i => i.id === selected)
  return <section className="incident-panel" aria-labelledby="incident-title">
    <h2 id="incident-title">Incidencias y asistencia</h2>
    {error && <p role="alert" className="incident-error">{error}</p>}
    <button type="button" disabled={busy} onClick={() => { setError(''); setRevision(v => v + 1) }}>Actualizar incidencias</button>
    {active && <>
      <h3>Incidencias activas de la máquina</h3>
      <p>Si la avería ya está registrada, incorpórate en lugar de crear otra.</p>
      {open.length === 0 && <p>No hay incidencias activas en el listado.</p>}
      <div className="incident-list">{open.map(i => <div className="incident-entry" key={i.id}>
        <strong>{i.status.replace('_', ' ')} · {new Date(i.openedAt).toLocaleString('es-ES')}</strong>
        <p>{i.symptomText}</p>
        <button type="button" disabled={busy} onClick={() => void join(i.id)}>Incorporarme / continuar</button>
      </div>)}</div>
      <form className="incident-form" onSubmit={event => void create(event)}>
        <label htmlFor="incident-symptom">Describir una avería diferente</label>
        <textarea id="incident-symptom" rows={3} maxLength={2000} required value={symptom}
          onChange={event => setSymptom(event.target.value)} />
        <button type="submit" disabled={busy}>Registrar nueva incidencia</button>
      </form>
    </>}
    <h3>Historial de incidencias visibles</h3>
    <div className="incident-list">{history.map(i => <button key={i.id} type="button"
      aria-pressed={selected === i.id} disabled={busy} onClick={() => setSelected(i.id)}>
      <strong>{i.status.replace('_', ' ')}</strong> · {new Date(i.openedAt).toLocaleString('es-ES')}
      <span>{i.symptomText}</span>
    </button>)}</div>
    {history.length === 0 && <p>No hay incidencias visibles.</p>}
    {more && <p className="incident-note">Se muestran hasta 50 incidencias por listado.</p>}
    {chosen && <IncidentConversation key={chosen.id} incident={chosen} request={request}
      machineActive={active} revision={revision} />}
  </section>
}

type Request = <T>(path: string, method?: 'GET' | 'POST', body?: object) => Promise<T>

function IncidentConversation({ incident, request, machineActive, revision }: {
  incident: Incident; request: Request; machineActive: boolean; revision: number
}) {
  const [participants, setParticipants] = useState<Participant[]>([])
  const [messages, setMessages] = useState<IncidentMessage[]>([])
  const [status, setStatus] = useState(incident.status)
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
        const first = await request<Page<IncidentMessage>>(base + '/messages?size=50')
        const last = first.totalPages > 1
          ? await request<Page<IncidentMessage>>(base + '/messages?size=50&page=' + (first.totalPages - 1)) : first
        if (!cancelled) {
          setStatus(detail.status); setParticipants(people); setMessages(last.content)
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
  async function action(path: string, body: object = {}, sent = false) {
    if (busy) return
    setBusy(true); setError('')
    try {
      await request(base + path, 'POST', body)
      if (sent) setMessageText('')
    } catch (e) { setError(e instanceof Error ? e.message : 'No se pudo completar la acción') }
    finally { setReady(false); setReload(v => v + 1); setBusy(false) }
  }
  function send(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (canAct && own && messageText.trim()) void action('/messages', { content: messageText.trim() }, true)
  }

  return <div className="incident-chat">
    <h3>Conversación compartida</h3>
    <p>{incident.symptomText} · <strong>{status.replace('_', ' ')}</strong></p>
    {error && <p role="alert" className="incident-error">{error}</p>}
    <button type="button" disabled={busy} onClick={() => { setError(''); setReload(v => v + 1) }}>Actualizar conversación</button>
    {!ready && <p role="status">Información pendiente de actualización.</p>}
    <h4>Participantes activos ({participants.length})</h4>
    <ul className="incident-people">{participants.map(p => <li key={p.id}>
      <strong>{p.displayName ?? 'Usuario'}</strong>{p.own ? ' (tú)' : ''}
      <span> Desde {new Date(p.joinedAt).toLocaleString('es-ES')}</span>
    </li>)}</ul>
    {canAct && <div className="incident-actions">
      {!own ? <button type="button" disabled={busy} onClick={() => void action('/participants/join')}>Incorporarme</button> : <>
        <button type="button" disabled={busy} onClick={() => void action('/participants/' + own.id + '/confirm')}>Sigo trabajando</button>
        <button type="button" disabled={busy} onClick={() => void action('/participants/' + own.id + '/leave')}>Finalizar mi participación</button>
      </>}
    </div>}
    {more && <p className="incident-note">Mostrando la última página de mensajes.</p>}
    <ol className="incident-messages">{messages.map(m => <li key={m.id}>
      <strong>{m.role === 'USER' ? m.authorDisplayName ?? 'Autor desconocido' : m.role === 'ASSISTANT' ? 'Asistente (simulación)' : 'Sistema'}</strong>
      <small> · {new Date(m.createdAt).toLocaleString('es-ES')}</small><p>{m.content}</p>
    </li>)}</ol>
    {messages.length === 0 && <p>Aún no hay mensajes.</p>}
    {canAct && own ? <form className="incident-form" onSubmit={send}>
      <label htmlFor="incident-message">Nuevo mensaje</label>
      <textarea id="incident-message" rows={3} maxLength={8000} required value={messageText}
        onChange={event => setMessageText(event.target.value)} />
      <button type="submit" disabled={busy}>Enviar mensaje</button>
    </form> : <p>Modo lectura. Para escribir necesitas una participación activa en una incidencia abierta.</p>}
    <p className="incident-note">Las respuestas simuladas no son instrucciones técnicas.</p>
  </div>
}
