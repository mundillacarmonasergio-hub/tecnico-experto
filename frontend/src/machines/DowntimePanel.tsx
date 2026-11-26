import { useEffect, useState, type FormEvent } from 'react'
import { incidentRequest } from '../incidents/api'
import './DowntimePanel.css'

type Downtime = {
  id: string
  machineUid: string
  startedAt: string
  startNote: string | null
}

type Props = {
  uid: string
  active: boolean
  accessToken: string
  onRefresh: () => Promise<string | null>
}

export function DowntimePanel({ uid, active, accessToken, onRefresh }: Props) {
  const [current, setCurrent] = useState<Downtime | null>(null)
  const [ready, setReady] = useState(false)
  const [busy, setBusy] = useState(false)
  const [formOpen, setFormOpen] = useState(false)
  const [start, setStart] = useState('')
  const [note, setNote] = useState('')
  const [error, setError] = useState('')
  const [revision, setRevision] = useState(0)
  const base = '/api/machines/' + encodeURIComponent(uid) + '/downtimes'

  useEffect(() => {
    let cancelled = false
    void incidentRequest<Downtime | undefined>(base + '/active', accessToken, onRefresh)
      .then(row => {
        if (!cancelled) { setCurrent(row ?? null); setReady(true) }
      })
      .catch(e => {
        if (!cancelled) { setReady(false); setError(e instanceof Error ? e.message : 'No se pudo consultar la parada') }
      })
    return () => { cancelled = true }
  }, [base, accessToken, onRefresh, revision])

  async function register(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!ready || busy || current || !active) return
    setBusy(true); setError('')
    try {
      const startedAt = start ? new Date(start).toISOString() : undefined
      const row = await incidentRequest<Downtime>(base, accessToken, onRefresh, 'POST', {
        startedAt, note: note.trim() || undefined,
      })
      setCurrent(row); setFormOpen(false); setStart(''); setNote('')
    } catch (e) {
      setError(e instanceof Error ? e.message : 'No se pudo registrar la parada')
    } finally {
      setBusy(false); setReady(false); setRevision(v => v + 1)
    }
  }

  return <section className="downtime-panel" aria-labelledby="downtime-title">
    <h2 id="downtime-title">Parada de producción</h2>
    {error && <p role="alert" className="downtime-error">{error}</p>}
    <button className="downtime-btn" type="button" disabled={busy} onClick={() => {
      setError(''); setReady(false); setRevision(v => v + 1)
    }}>Actualizar estado de parada</button>
    {!ready && <p role="status">Consultando registro de parada...</p>}
    {ready && current && <div className="downtime-active">
      <strong>Parada activa registrada</strong>
      <p>Inicio: {new Date(current.startedAt).toLocaleString('es-ES')}</p>
      {current.startNote && <p>{current.startNote}</p>}
    </div>}
    {ready && !current && <p>No consta ninguna parada activa. Esto no confirma que la máquina esté produciendo.</p>}
    {ready && active && !current && <>
      <button type="button" className="downtime-btn downtime-btn--start" aria-expanded={formOpen}
        disabled={busy} onClick={() => setFormOpen(v => !v)}>Registrar inicio de parada</button>
      {formOpen && <form className="downtime-form" onSubmit={register}>
        <label htmlFor="downtime-start">Inicio real (opcional: deja vacío para registrar ahora)</label>
        <input type="datetime-local" id="downtime-start" value={start} onChange={e => setStart(e.target.value)} disabled={busy} />
        <label htmlFor="downtime-note">Observaciones (opcional)</label>
        <textarea id="downtime-note" rows={3} maxLength={4000} value={note} onChange={e => setNote(e.target.value)} disabled={busy} />
        <p>Registra la parada solo si la máquina ha dejado de producir. No realiza ninguna maniobra sobre la máquina.</p>
        <button type="submit" className="downtime-btn downtime-btn--start" disabled={busy}>{busy ? 'Registrando...' : 'Confirmar inicio de parada'}</button>
      </form>}
    </>}
  </section>
}
