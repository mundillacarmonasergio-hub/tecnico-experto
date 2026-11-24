import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { incidentRequest, type Incident, type IncidentMessage, type Page } from './api'
import './IncidentPanel.css'

type Props = {
  uid: string
  accessToken: string
  onRefresh: () => Promise<string | null>
  active: boolean
}

export function IncidentPanel({ uid, accessToken, onRefresh, active }: Props) {
  const [incidents, setIncidents] = useState<Incident[]>([])
  const [selected, setSelected] = useState<string | null>(null)
  const [messages, setMessages] = useState<IncidentMessage[]>([])
  const [symptom, setSymptom] = useState('')
  const [messageText, setMessageText] = useState('')
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const [sending, setSending] = useState(false)
  const [hasMore, setHasMore] = useState(false)

  const request = useCallback(<T,>(path: string, method: 'GET' | 'POST' = 'GET', body?: object) =>
    incidentRequest<T>(path, accessToken, onRefresh, method, body), [accessToken, onRefresh])

  const loadIncidents = useCallback(async () => {
    const page = await request<Page<Incident>>(`/api/machines/${encodeURIComponent(uid)}/incidents?size=50`)
    setIncidents(page.content)
    setHasMore(page.totalPages > 1)
  }, [request, uid])

  const loadMessages = useCallback(async (id: string) => {
    const page = await request<Page<IncidentMessage>>(`/api/incidents/${encodeURIComponent(id)}/messages?size=50`)
    setMessages(page.content)
  }, [request])

  useEffect(() => {
    let cancelled = false
    void request<Page<Incident>>(`/api/machines/${encodeURIComponent(uid)}/incidents?size=50`)
      .then(page => { if (!cancelled) { setIncidents(page.content); setHasMore(page.totalPages > 1) } })
      .catch(err => { if (!cancelled) setError(err instanceof Error ? err.message : 'Error de conexión') })
    return () => { cancelled = true }
  }, [request, uid])

  useEffect(() => {
    if (!selected) return
    let cancelled = false
    void request<Page<IncidentMessage>>(`/api/incidents/${encodeURIComponent(selected)}/messages?size=50`)
      .then(page => { if (!cancelled) setMessages(page.content) })
      .catch(err => { if (!cancelled) setError(err instanceof Error ? err.message : 'Error de conexión') })
    return () => { cancelled = true }
  }, [request, selected])

  async function create(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!symptom.trim() || loading) return
    setLoading(true); setError('')
    try {
      const created = await request<Incident>(`/api/machines/${encodeURIComponent(uid)}/incidents`, 'POST', { symptomText: symptom.trim() })
      setSymptom('')
      await loadIncidents()
      setSelected(created.id)
    } catch (err) { setError(err instanceof Error ? err.message : 'No se pudo registrar la incidencia') }
    finally { setLoading(false) }
  }

  async function send(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selected || !messageText.trim() || sending) return
    setSending(true); setError('')
    try {
      await request<IncidentMessage>(`/api/incidents/${encodeURIComponent(selected)}/messages`, 'POST', { content: messageText.trim() })
      setMessageText('')
      await loadMessages(selected)
    } catch (err) { setError(err instanceof Error ? err.message : 'No se pudo enviar el mensaje') }
    finally { setSending(false) }
  }

  const selectedIncident = incidents.find(item => item.id === selected)
  return (
    <section className="incident-panel" aria-labelledby="incident-title">
      <h2 id="incident-title">Incidencias y asistencia</h2>
      <p>Registra una avería y consulta sus mensajes. Las respuestas simuladas no son instrucciones técnicas.</p>
      {error && <p role="alert" className="incident-error">{error}</p>}
      {active && <form className="incident-form" onSubmit={event => void create(event)}>
        <label htmlFor="incident-symptom">Describir nueva incidencia</label>
        <textarea id="incident-symptom" rows={3} maxLength={2000} required value={symptom}
          onChange={event => setSymptom(event.target.value)} placeholder="Describe los síntomas observados" />
        <button type="submit" disabled={loading}>{loading ? 'Registrando...' : 'Registrar incidencia'}</button>
      </form>}
      <h3>Historial de incidencias</h3>
      {incidents.length === 0 && <p>Todavía no hay incidencias visibles.</p>}
      <div className="incident-list">
        {incidents.map(incident => (
          <button key={incident.id} type="button" aria-pressed={selected === incident.id}
            onClick={() => { setSelected(incident.id); setMessages([]); setError('') }}>
            <strong>{incident.status.replace('_', ' ')}</strong> · {new Date(incident.openedAt).toLocaleString('es-ES')}
            <span>{incident.symptomText}</span>
          </button>
        ))}
      </div>
      {hasMore && <p className="incident-note">Mostrando las 50 incidencias más recientes. La paginación completa se añadirá en una mejora posterior.</p>}
      {selectedIncident && <div className="incident-chat">
        <h3>Conversación de la incidencia</h3>
        <p>Estado: <strong>{selectedIncident.status.replace('_', ' ')}</strong></p>
        {messages.length === 0 && <p>Aún no hay mensajes.</p>}
        <ol className="incident-messages">
          {messages.map(message => <li key={message.id}>
            <strong>{message.role === 'USER' ? 'Operario/técnico' : message.role === 'ASSISTANT' ? 'Respuesta simulada' : 'Sistema'}</strong>
            <p>{message.content}</p>
          </li>)}
        </ol>
        {selectedIncident.status !== 'CERRADA' && <form className="incident-form" onSubmit={event => void send(event)}>
          <label htmlFor="incident-message">Nuevo mensaje</label>
          <textarea id="incident-message" rows={3} maxLength={8000} required
            value={messageText} onChange={event => setMessageText(event.target.value)} />
          <button type="submit" disabled={sending}>{sending ? 'Enviando...' : 'Enviar mensaje'}</button>
        </form>}
      </div>}
    </section>
  )
}
