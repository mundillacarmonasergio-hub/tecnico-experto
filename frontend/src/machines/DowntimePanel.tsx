import { useEffect, useState } from 'react'
import { incidentRequest } from '../incidents/api'
import './DowntimePanel.css'

type Downtime = { id: string; machineUid: string; startedAt: string; startNote: string | null }
type Props = { uid: string; active: boolean; accessToken: string; onRefresh: () => Promise<string | null> }

export function DowntimePanel({ uid, accessToken, onRefresh }: Props) {
  const [current, setCurrent] = useState<Downtime | null>(null)
  const [ready, setReady] = useState(false)
  const [error, setError] = useState('')
  const base = '/api/machines/' + encodeURIComponent(uid) + '/downtimes'

  useEffect(() => {
    let cancelled = false
    let generation = 0
    async function load() {
      const version = ++generation
      try {
        const row = await incidentRequest<Downtime | undefined>(base + '/active', accessToken, onRefresh)
        if (!cancelled && version === generation) { setCurrent(row ?? null); setReady(true); setError('') }
      } catch (e) {
        if (!cancelled && version === generation) {
          setReady(false); setError(e instanceof Error ? e.message : 'No se pudo consultar la parada')
        }
      }
    }
    void load()
    const timer = window.setInterval(() => void load(), 15000)
    const refresh = () => void load()
    window.addEventListener('machine-downtime-changed', refresh)
    return () => { cancelled = true; window.clearInterval(timer); window.removeEventListener('machine-downtime-changed', refresh) }
  }, [base, accessToken, onRefresh])

  return <section className="downtime-panel" aria-labelledby="downtime-title">
    <h2 id="downtime-title">Parada de producción</h2>
    {error && <p role="alert" className="downtime-error">{error}</p>}
    {!ready && !error && <p role="status">Consultando registro de parada...</p>}
    {ready && current && <div className="downtime-active">
      <strong>Parada activa registrada</strong>
      <p>Inicio: {new Date(current.startedAt).toLocaleString('es-ES')}</p>
      {current.startNote && <p>{current.startNote}</p>}
    </div>}
    {ready && !current && <p>No consta ninguna parada activa.</p>}
  </section>
}
