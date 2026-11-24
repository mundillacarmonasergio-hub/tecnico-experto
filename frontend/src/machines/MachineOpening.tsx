import './MachineOpening.css'

/** Duración compartida entre la barra de progreso y la navegación. */
export const MACHINE_OPENING_DURATION_MS = 2000

type Props = {
  uid: string
  method: 'qr' | 'manual'
}

/** Confirmación de lectura/entrada, no de existencia de la máquina. */
export function MachineOpening({ uid, method }: Props) {
  return (
    <div className="machine-opening" role="status" aria-live="polite">
      <span className="machine-opening-icon" aria-hidden="true">
        {method === 'qr' ? '✓' : '→'}
      </span>
      <h2>{method === 'qr' ? 'QR reconocido' : 'Código recibido'}</h2>
      <p>Accediendo a la máquina <strong>{uid}</strong>…</p>
      <div className="machine-opening-progress" aria-hidden="true">
        <span
          className="machine-opening-progress-fill"
          style={{ animationDuration: `${MACHINE_OPENING_DURATION_MS}ms` }}
        />
      </div>
    </div>
  )
}
