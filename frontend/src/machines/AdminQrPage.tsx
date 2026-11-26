import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router'
import { getMachine, MachineApiError, validMachineUid, type Machine } from './api'
import { MachineQr } from './MachineQr'
import './AdminQrPage.css'

type Props = {
  accessToken: string
  onRefresh: () => Promise<string | null>
}

type View =
  | { kind: 'loading' }
  | { kind: 'forbidden'; uid: string }
  | { kind: 'error'; uid: string; message: string }
  | { kind: 'ready'; uid: string; machine: Machine }

/**
 * La generación de etiquetas es una herramienta de administración, no de operarios.
 * Se comprueba /api/users/me ANTES de consultar la ficha.
 * Es una restricción de interfaz: para operaciones privilegiadas futuras habrá
 * que imponer también hasRole('ADMIN') en el backend.
 */
export function AdminQrPage({ accessToken, onRefresh }: Props) {
  const { uid } = useParams<'uid'>()
  const [view, setView] = useState<View>({ kind: 'loading' })

  useEffect(() => {
    const controller = new AbortController()
    let alive = true

    async function load() {
      if (!uid || !validMachineUid(uid)) {
        if (alive) setView({ kind: 'error', uid: uid ?? '', message: 'El identificador de máquina no es válido.' })
        return
      }

      try {
        let token = accessToken
        let response = await fetch('/api/users/me', {
          headers: { Authorization: `Bearer ${token}` },
          credentials: 'same-origin',
          cache: 'no-store',
          signal: controller.signal,
        })
        if (response.status === 401) {
          const renewed = await onRefresh()
          if (!renewed || !alive || controller.signal.aborted) return
          token = renewed
          response = await fetch('/api/users/me', {
            headers: { Authorization: `Bearer ${token}` },
            credentials: 'same-origin',
            cache: 'no-store',
            signal: controller.signal,
          })
        }
        if (!response.ok) throw new Error(`No se ha podido comprobar tu cuenta (HTTP ${response.status}).`)

        const profile: unknown = await response.json()
        if (
          !profile || typeof profile !== 'object' || !('role' in profile) ||
          profile.role !== 'ADMIN'
        ) {
          if (alive) setView({ kind: 'forbidden', uid })
          return
        }

        const machine = await getMachine(uid, token, onRefresh, controller.signal)
        if (alive) setView({ kind: 'ready', uid, machine })
      } catch (reason) {
        if (!alive || controller.signal.aborted) return
        const message = reason instanceof MachineApiError || reason instanceof Error
          ? reason.message : 'No se ha podido cargar la etiqueta.'
        setView({ kind: 'error', uid: uid ?? '', message })
      }
    }

    void load()
    return () => {
      alive = false
      controller.abort()
    }
  }, [uid, accessToken, onRefresh])

  const visibleView = view.kind !== 'loading' && view.uid !== uid
    ? { kind: 'loading' as const }
    : view

  return (
    <main className="admin-qr-page">
      <nav className="admin-qr-nav">
        <Link to="/admin?tab=machines">← Volver a administración</Link>
      </nav>
      <section className="admin-qr-card">
        <h1>Etiquetas QR de máquinas</h1>
        {visibleView.kind === 'loading' && <p role="status">Comprobando permisos y cargando etiqueta...</p>}
        {visibleView.kind === 'forbidden' && (
          <p role="alert">Esta pantalla está reservada a administradores.</p>
        )}
        {visibleView.kind === 'error' && <p role="alert">{visibleView.message}</p>}
        {visibleView.kind === 'ready' && (
          <>
            <p>Genera la etiqueta de <strong>{visibleView.machine.name}</strong> para pegarla físicamente en la máquina.</p>
            <MachineQr uid={visibleView.machine.uid} name={visibleView.machine.name} />
          </>
        )}
      </section>
    </main>
  )
}
