import { useEffect, useRef } from 'react'
import './SplashScreen.css'

const DURATION = 4600
const TAU = Math.PI * 2
type Particle = { x: number; y: number; z: number; light: number; phase: number; size: number }

function bloom(): Particle[] {
  let seed = 713
  const random = () => {
    seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0
    return seed / 4294967296
  }
  const points: Particle[] = []
  for (let layer = 0; layer < 3; layer++) {
    const count = [5, 7, 9][layer]
    const radius = [0.39, 0.66, 0.94][layer]
    for (let petal = 0; petal < count; petal++) {
      const angle = petal * TAU / count + layer * 0.48
      for (let i = 0; i < 125; i++) {
        const u = Math.sqrt(random())
        const v = 2 * random() - 1
        const width = Math.sin(Math.PI * u) ** 0.65 * radius * 0.43
        const radial = radius * (0.14 + 0.86 * u)
        const lateral = v * width
        const z = (1 - layer * 0.22) * (0.45 * Math.sin(Math.PI * u) + 0.30 * u * u)
          + 0.20 * v * v * u
        points.push({
          x: radial * Math.cos(angle) - lateral * Math.sin(angle),
          y: radial * Math.sin(angle) + lateral * Math.cos(angle),
          z,
          light: 0.35 + 0.65 * random(),
          phase: random() * TAU,
          size: 0.65 + random() * 0.85,
        })
      }
    }
  }
  for (let i = 0; i < 240; i++) {
    const angle = i * 2.399963
    const r = 0.24 * Math.sqrt(i / 240)
    points.push({ x: r * Math.cos(angle), y: r * Math.sin(angle), z: 0.48 - r,
      light: 0.8 + random() * 0.2, phase: random() * TAU, size: 1.1 })
  }
  return points
}

const particles = bloom()
const clamp = (n: number) => Math.min(1, Math.max(0, n))
const ease = (n: number) => { const t = clamp(n); return t * t * (3 - 2 * t) }

export function SplashScreen({ onFinish }: { onFinish: () => void }) {
  const canvas = useRef<HTMLCanvasElement>(null)
  useEffect(() => {
    const element = canvas.current
    const ctx = element?.getContext('2d')
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    const timer = window.setTimeout(onFinish, reduced ? 250 : DURATION)
    if (!element || !ctx) return () => window.clearTimeout(timer)
    const start = performance.now()
    let frame = 0
    let width = 0
    let height = 0
    const resize = () => {
      const bounds = element.getBoundingClientRect()
      width = bounds.width
      height = bounds.height
      const dpr = Math.min(window.devicePixelRatio || 1, 2)
      element.width = Math.max(1, Math.round(width * dpr))
      element.height = Math.max(1, Math.round(height * dpr))
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
    }
    const draw = (time: number) => {
      const elapsed = reduced ? 3000 : time - start
      const open = ease((elapsed - 150) / 2650)
      const scale = Math.min(width, height) * (0.025 + 0.40 * open)
      const rotation = elapsed * 0.00020
      const c = Math.cos(rotation)
      const s = Math.sin(rotation)
      const tilt = 0.33
      ctx.clearRect(0, 0, width, height)
      const glow = ctx.createRadialGradient(width / 2, height / 2, 0, width / 2, height / 2, scale * 1.3 + 1)
      glow.addColorStop(0, 'rgba(105,153,211,0.14)')
      glow.addColorStop(1, 'rgba(105,153,211,0)')
      ctx.fillStyle = glow
      ctx.fillRect(0, 0, width, height)
      const projected = particles.map(p => {
        const bud = 0.25 + 0.75 * open
        const x = (p.x * c - p.y * s) * bud
        const y = (p.x * s + p.y * c) * bud
        const z = p.z * (1.25 - 0.25 * open)
        const py = y * Math.cos(tilt) - z * Math.sin(tilt)
        const depth = y * Math.sin(tilt) + z * Math.cos(tilt)
        const perspective = 3.6 / (3.6 - depth)
        return { p, x: width / 2 + x * scale * perspective, y: height / 2 + py * scale * perspective, depth }
      }).sort((a, b) => a.depth - b.depth)
      for (const { p, x, y, depth } of projected) {
        const shimmer = 0.9 + 0.1 * Math.sin(elapsed * 0.003 + p.phase)
        const light = clamp(p.light * 0.66 + depth * 0.55)
        const alpha = (0.25 + 0.75 * open) * (0.42 + 0.58 * light) * shimmer
        ctx.fillStyle = `rgba(${Math.round(93 + light * 145)},${Math.round(130 + light * 112)},${Math.round(177 + light * 77)},${alpha})`
        const size = p.size * (0.65 + 0.65 * open) * Math.min(1.3, width / 320)
        ctx.fillRect(x, y, size, size)
      }
      if (!reduced && elapsed < DURATION) frame = window.requestAnimationFrame(draw)
    }
    resize()
    draw(start)
    const onResize = () => { resize(); if (reduced) draw(start) }
    window.addEventListener('resize', onResize)
    return () => {
      window.clearTimeout(timer)
      window.cancelAnimationFrame(frame)
      window.removeEventListener('resize', onResize)
    }
  }, [onFinish])

  return <main className="splash-screen" aria-label="Bienvenida a Técnico Experto">
    <div className="splash-center">
      <canvas ref={canvas} className="splash-bloom" aria-hidden="true" />
      <div className="splash-brand">
        <h1>Técnico Experto</h1>
        <p>Asistencia industrial inteligente</p>
        <div className="splash-progress" aria-hidden="true"><span /></div>
      </div>
    </div>
    <button type="button" className="splash-skip" onClick={onFinish}>Omitir introducción</button>
  </main>
}
