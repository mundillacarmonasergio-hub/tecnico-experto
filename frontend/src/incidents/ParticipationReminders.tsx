import { useEffect, useRef, useState } from 'react'
import { incidentRequest } from './api'
import './ParticipationReminders.css'

type Reminder = { incidentId: string; participationId: string; machineUid: string; symptomText: string; deadline: string }

export function ParticipationReminders({ accessToken, onRefresh }: {
  accessToken: string; onRefresh: () => Promise<string | null>
}) {
  const [pending, setPending] = useState<Reminder[]>([])
  const [now, setNow] = useState(Date.now)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const dialog = useRef<HTMLDialogElement>(null)
  const generation = useRef(0)
  const current = pending.find(p => Date.parse(p.deadline) > now)
  useEffect(() => {
    let cancelled = false
    let running = false
    async function poll() {
      if (running) return
      running = true
      const version = generation.current
      try {
        const rows = await incidentRequest<Reminder[]>('/api/incidents/reminders', accessToken, onRefresh)
        if (!cancelled && version === generation.current) { setPending(rows); setNow(Date.now()) }
      } catch { /* conservar avisos previos durante fallos de red */ }
      finally { running = false }
    }
    void poll()
    const timer = window.setInterval(() => void poll(), 10000)
    window.addEventListener('focus', poll)
    return () => { cancelled = true; window.clearInterval(timer); window.removeEventListener('focus', poll) }
  }, [accessToken, onRefresh])
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(timer)
  }, [])
  useEffect(() => {
    const element = dialog.current
    if (current && element && !element.open) element.showModal()
    if (!current && element?.open) element.close()
  }, [current])
  async function answer(reminder: Reminder, continuing: boolean) {
    if (busy) return
    setBusy(true); setError(''); generation.current++
    try {
      await incidentRequest('/api/incidents/' + reminder.incidentId + '/participants/' + reminder.participationId + (continuing ? '/confirm' : '/leave'), accessToken, onRefresh, 'POST', {})
      setPending(rows => rows.filter(p => p.participationId !== reminder.participationId))
      window.dispatchEvent(new Event('incident-participation-changed'))
    } catch (e) { setError(e instanceof Error ? e.message : 'No se pudo registrar la respuesta.') }
    finally { generation.current++; setBusy(false) }
  }
  const seconds = current ? Math.max(0, Math.ceil((Date.parse(current.deadline) - now) / 1000)) : 0
  return <dialog ref={dialog} className="participation-reminder" aria-labelledby="participation-reminder-title" onCancel={e => e.preventDefault()}>
    {current && <>
      <h2 id="participation-reminder-title">¿Sigues trabajando en la incidencia?</h2>
      <p className="reminder-machine">{current.machineUid}</p>
      <p>{current.symptomText}</p>
      <p>Ha llegado el momento de confirmar si continúas trabajando. Los avisos se repiten a los 60, 30 y después cada 15 minutos, desde el inicio o tu última confirmación.</p>
      <p>Tiempo restante para responder</p>
      <div className="reminder-countdown">{String(Math.floor(seconds / 60)).padStart(2, '0')}:{String(seconds % 60).padStart(2, '0')}</div>
      {error && <p role="alert" className="reminder-error">{error}</p>}
      <button type="button" disabled={busy} onClick={() => void answer(current, true)}>Sí, sigo trabajando</button>
      <button type="button" className="reminder-leave" disabled={busy} onClick={() => void answer(current, false)}>No, finalizar mi participación</button>
      <small>Si no respondes, finalizará tu participación. La incidencia solo se cerrará si no quedan participantes activos.</small>
    </>}
  </dialog>
}
