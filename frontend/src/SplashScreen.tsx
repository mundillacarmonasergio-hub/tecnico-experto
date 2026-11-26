import { useEffect, useRef } from 'react'
import './SplashScreen.css'

const DURATION = 7600
const TAU = Math.PI * 2
const GLYPHS = '.:-=+*#%@'
const COLORS = ['#35506c', '#4a6584', '#607e9e', '#7897b9', '#94b1d0', '#aec7e0', '#c8dcf0', '#e1edfa', '#f5faff']
const clamp = (n: number) => Math.min(1, Math.max(0, n))
const ease = (n: number) => { const t = clamp(n); return t * t * (3 - 2 * t) }

type Sample = { x: number; y: number; z: number; light: number; u: number; angle: number }

// Superficies de pétalos densamente muestreadas; el resultado visible son
// caracteres ASCII en una cuadrícula monoespaciada, con profundidad por celda.
function rose(): Sample[] {
  const points: Sample[] = []
  const rings = [
    { petals: 5, radius: 0.96, height: 0.02, offset: 0.1, width: 0.52 },
    { petals: 5, radius: 0.73, height: 0.17, offset: 0.73, width: 0.45 },
    { petals: 5, radius: 0.49, height: 0.31, offset: 1.15, width: 0.36 },
    { petals: 3, radius: 0.26, height: 0.43, offset: 1.65, width: 0.29 },
  ]
  for (const ring of rings) {
    for (let petal = 0; petal < ring.petals; petal++) {
      const base = petal * TAU / ring.petals + ring.offset
      for (let a = 0; a <= 60; a++) {
        const u = a / 60
        for (let b = 0; b <= 32; b++) {
          const v = b / 16 - 1
          const angle = base + 0.32 * u
          const radial = ring.radius * (0.12 + 0.88 * u - 0.10 * v * v * u)
          const lateral = v * ring.width * Math.sin(Math.PI * u / 1.4) ** 0.8 * ring.radius
          const z = ring.height + 0.25 * Math.sin(Math.PI * u) + 0.16 * u * u + 0.24 * v * v * u
          const light = clamp(0.18 + 0.47 * u + 0.22 * v + 0.23 * Math.cos(base - 0.7) + 0.16 * v * v)
          points.push({
            x: radial * Math.cos(angle) - lateral * Math.sin(angle),
            y: radial * Math.sin(angle) + lateral * Math.cos(angle),
            z, light, u, angle,
          })
        }
      }
    }
  }
  return points
}

const surface = rose()

export function SplashScreen({ onFinish }: { onFinish: () => void }) {
  const canvas = useRef<HTMLCanvasElement>(null)
  useEffect(() => {
    const element = canvas.current
    const ctx = element?.getContext('2d')
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    const timer = window.setTimeout(onFinish, reduced ? 2600 : DURATION)
    if (!element || !ctx) return () => window.clearTimeout(timer)
    const start = performance.now()
    let frame = 0
    let lastFrame = -100
    let width = 1
    let height = 1
    let cellWidth = 7
    let cellHeight = 11
    let cols = 1
    let rows = 1
    let depths = new Float32Array(1)
    let shades = new Int8Array(1)
    const resize = () => {
      const bounds = element.getBoundingClientRect()
      width = Math.max(1, bounds.width)
      height = Math.max(1, bounds.height)
      const dpr = Math.min(window.devicePixelRatio || 1, 2)
      element.width = Math.round(width * dpr)
      element.height = Math.round(height * dpr)
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
      const fontSize = Math.max(8, Math.min(13, width / 67))
      ctx.font = fontSize + 'px ui-monospace, SFMono-Regular, Menlo, Consolas, monospace'
      ctx.textBaseline = 'middle'
      cellWidth = ctx.measureText('M').width
      cellHeight = fontSize * 1.05
      cols = Math.max(1, Math.floor(width / cellWidth))
      rows = Math.max(1, Math.floor(height / cellHeight))
      depths = new Float32Array(cols * rows)
      shades = new Int8Array(cols * rows)
    }
    const render = (elapsed: number) => {
      const open = ease((elapsed - 150) / 3300)
      const size = Math.min(width, height) * (0.075 + 0.355 * open)
      const rotation = elapsed * 0.00024
      const c = Math.cos(rotation), s = Math.sin(rotation)
      const tilt = 0.29 + 0.12 * Math.sin(elapsed * 0.0008)
      const ct = Math.cos(tilt), st = Math.sin(tilt)
      depths.fill(-Infinity)
      shades.fill(-1)
      for (const p of surface) {
        const spread = 0.36 + 0.64 * open
        const x = (p.x * c - p.y * s) * spread
        const y = (p.x * s + p.y * c) * spread
        const z = p.z + (1 - open) * p.u * 0.44
        const depth = y * st + z * ct
        const perspective = 3.8 / (3.8 - depth)
        const px = width / 2 + x * size * perspective
        const py = height / 2 + 0.035 * height + (y * ct - z * st) * size * perspective
        const col = Math.floor(px / cellWidth)
        const row = Math.floor(py / cellHeight)
        if (col < 0 || row < 0 || col >= cols || row >= rows) continue
        const index = row * cols + col
        if (depth <= depths[index]) continue
        depths[index] = depth
        const light = clamp(p.light + 0.12 * Math.cos(p.angle + rotation - 0.8) + 0.13 * depth)
        shades[index] = Math.min(GLYPHS.length - 1, Math.round(light * (GLYPHS.length - 1)))
      }
      ctx.clearRect(0, 0, width, height)
      for (let i = 0; i < shades.length; i++) {
        const shade = shades[i]
        if (shade < 0) continue
        ctx.fillStyle = COLORS[shade]
        ctx.fillText(GLYPHS[shade], (i % cols) * cellWidth, (Math.floor(i / cols) + 0.5) * cellHeight)
      }
    }
    const draw = (time: number) => {
      const elapsed = time - start
      if (time - lastFrame >= 1000 / 30) {
        render(elapsed)
        lastFrame = time
      }
      if (elapsed < DURATION) frame = window.requestAnimationFrame(draw)
    }
    resize()
    if (reduced) render(4400)
    else { render(0); frame = window.requestAnimationFrame(draw) }
    const onResize = () => { resize(); if (reduced) render(4400) }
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
