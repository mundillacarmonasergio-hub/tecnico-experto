import { useEffect, useRef, useState } from 'react'
import { makeAsciiFrame, DURATION, DISSOLVE_END, GLYPHS, COLORS } from './splashAscii.mjs'
import './SplashScreen.css'

export function SplashScreen({ onFinish }: { onFinish: () => void }) {
  const canvas = useRef<HTMLCanvasElement>(null)
  const [animate, setAnimate] = useState(() => !window.matchMedia('(prefers-reduced-motion: reduce)').matches)
  const [brand, setBrand] = useState(false)
  useEffect(() => {
    const el = canvas.current
    const ctx = el?.getContext('2d')
    if (!el || !ctx) { const t = window.setTimeout(onFinish, 1200); return () => window.clearTimeout(t) }
    let width = 1, height = 1, cols = 1, rows = 1, cw = 1, ch = 1
    let frame = 0, previous = 0, elapsed = 0, last = -100
    let revealed = false
    function resize() {
      if (!el || !ctx) return
      const rect = el.getBoundingClientRect()
      width = Math.max(1, rect.width); height = Math.max(1, rect.height)
      const dpr = Math.min(window.devicePixelRatio || 1, 2)
      el.width = Math.round(width * dpr); el.height = Math.round(height * dpr)
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
      const font = Math.max(5.5, Math.min(11, width / 63))
      ctx.font = font + 'px ui-monospace, Menlo, Consolas, monospace'
      ctx.textBaseline = 'middle'
      cw = ctx.measureText('M').width; ch = cw / .56
      cols = Math.max(1, Math.floor(width / cw)); rows = Math.max(1, Math.floor(height / ch))
    }
    function paint(ms: number) {
      if (!ctx) return
      ctx.clearRect(0, 0, width, height)
      for (const p of makeAsciiFrame(ms, cols, rows, !animate)) {
        ctx.globalAlpha = p.alpha
        ctx.fillStyle = COLORS[p.level]
        ctx.fillText(GLYPHS[p.level], p.col * cw, (p.row + .5) * ch)
      }
      ctx.globalAlpha = 1
    }
    function draw(now: number) {
      if (previous && !document.hidden) elapsed += Math.min(50, now - previous)
      previous = now
      if (elapsed - last >= 33) { paint(elapsed); last = elapsed }
      if (!revealed && elapsed >= DISSOLVE_END - 300) { revealed = true; setBrand(true) }
      if (elapsed >= DURATION + 900) { onFinish(); return }
      frame = window.requestAnimationFrame(draw)
    }
    resize()
    paint(animate ? 0 : 5200)
    const timer = animate ? undefined : window.setTimeout(onFinish, 3500)
    if (animate) frame = window.requestAnimationFrame(draw)
    const onResize = () => { resize(); paint(animate ? elapsed : 5200) }
    window.addEventListener('resize', onResize)
    return () => { window.cancelAnimationFrame(frame); window.clearTimeout(timer); window.removeEventListener('resize', onResize) }
  }, [animate, onFinish])
  return <main className="splash-screen" aria-label="Bienvenida a Técnico Experto">
    <canvas ref={canvas} className="splash-bloom" aria-hidden="true" />
    <div className={'splash-brand' + (brand || !animate ? ' splash-brand-visible' : '')}>
      <h1>Técnico Experto</h1><p>Asistencia industrial inteligente</p>
    </div>
    <div className="splash-controls">
      {!animate && <button type="button" className="splash-skip" onClick={() => { setBrand(false); setAnimate(true) }}>Reproducir animación</button>}
      <button type="button" className="splash-skip" onClick={onFinish}>Omitir introducción</button>
    </div>
  </main>
}
