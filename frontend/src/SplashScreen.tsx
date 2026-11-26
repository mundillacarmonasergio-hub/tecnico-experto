import { useEffect, useRef, useState } from 'react'
import './SplashScreen.css'

const DURATION = 8500
const TAU = Math.PI * 2
const GLYPHS = '.:-=+*#%@'
const COLORS = ['#58203e', '#853052', '#ad416f', '#d15b92', '#e97eaf', '#f49cc5', '#ffb9d9', '#ffdbec', '#fff0f7']
const clamp = (n: number) => Math.min(1, Math.max(0, n))
const ease = (n: number) => { const t = clamp(n); return t * t * (3 - 2 * t) }

type Sample = { x: number; y: number; z: number; light: number; u: number; angle: number; ring: number }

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
  for (const [ringIndex, ring] of rings.entries()) {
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
            z, light, u, angle, ring: ringIndex,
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
  const [animate, setAnimate] = useState(() => !window.matchMedia('(prefers-reduced-motion: reduce)').matches)
  const [fading, setFading] = useState(false)
  useEffect(() => {
    const element = canvas.current
    const ctx = element?.getContext('2d')
    if (!element || !ctx) {
      const timer = window.setTimeout(onFinish, 1200)
      return () => window.clearTimeout(timer)
    }
    const reduced = !animate
    let frame = 0
    let previous = 0
    let elapsed = 0
    let paintedAt = -100
    let ending = false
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
      const open = ease(elapsed / 4600)
      const size = Math.min(width, height) * (0.18 + 0.25 * open)
      const rotation = elapsed * 0.00065
      const c = Math.cos(rotation), s = Math.sin(rotation)
      const tilt = 0.80 - 0.37 * open + 0.19 * Math.sin(elapsed * 0.0012)
      const ct = Math.cos(tilt), st = Math.sin(tilt)
      depths.fill(-Infinity)
      shades.fill(-1)
      for (const p of surface) {
        // Las capas exteriores se abren primero; las interiores después.
        const unfolding = ease((elapsed - p.ring * 380) / 3800)
        const spread = 0.28 + 0.72 * unfolding
        const twist = (1 - unfolding) * (0.48 + p.ring * 0.10) * p.u
        const tc = Math.cos(twist), ts = Math.sin(twist)
        const xx = p.x * tc - p.y * ts
        const yy = p.x * ts + p.y * tc
        const x = (xx * c - yy * s) * spread
        const y = (xx * s + yy * c) * spread
        const z = p.z + (1 - unfolding) * p.u * (0.95 - p.ring * 0.12)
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
        const light = clamp(0.12 + 0.76 * p.light + 0.22 * Math.cos(p.angle + rotation - 0.8) + 0.12 * depth)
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
    // El reloj empieza cuando se dibuja el primer fotograma y no salta
    // al final si la pestaña estuvo oculta o el navegador estuvo ocupado.
    const draw = (time: number) => {
      if (previous !== 0 && !document.hidden) elapsed += Math.min(50, time - previous)
      previous = time
      if (elapsed - paintedAt >= 1000 / 30) {
        render(elapsed)
        paintedAt = elapsed
      }
      if (elapsed >= DURATION - 650 && !ending) { ending = true; setFading(true) }
      if (elapsed >= DURATION) { onFinish(); return }
      frame = window.requestAnimationFrame(draw)
    }
    resize()
    render(reduced ? 5500 : 0)
    // En modo de movimiento reducido se ofrece reproducir voluntariamente.
    const timer = reduced ? window.setTimeout(onFinish, 3500) : undefined
    if (!reduced) frame = window.requestAnimationFrame(draw)
    const onResize = () => { resize(); render(reduced ? 5500 : elapsed) }
    window.addEventListener('resize', onResize)
    return () => {
      window.clearTimeout(timer)
      window.cancelAnimationFrame(frame)
      window.removeEventListener('resize', onResize)
    }
  }, [onFinish, animate])

  return <main className={`splash-screen${fading ? " splash-fading" : ""}${animate ? "" : " splash-static"}`} aria-label="Bienvenida a Técnico Experto">
    <div className="splash-center">
      <canvas ref={canvas} className="splash-bloom" aria-hidden="true" />
      <div className="splash-brand">
        <h1>Técnico Experto</h1>
        <p>Asistencia industrial inteligente</p>
        <div className="splash-progress" aria-hidden="true"><span /></div>
      </div>
    </div>
    <div className="splash-controls">
      {!animate && <button type="button" className="splash-skip" onClick={() => setAnimate(true)}>Reproducir animación</button>}
      <button type="button" className="splash-skip" onClick={onFinish}>Omitir introducción</button>
    </div>
  </main>
}
