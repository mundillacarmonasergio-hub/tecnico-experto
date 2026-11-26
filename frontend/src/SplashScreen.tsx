import { useEffect, useRef, useState } from 'react'
import { makeAsciiFrame, DURATION, DISSOLVE_END, GLYPHS, COLORS, CORE_COLORS } from './splashAscii.mjs'
import './SplashScreen.css'

export function SplashScreen({ onFinish }: { onFinish: () => void }) {
  const canvas = useRef<HTMLCanvasElement>(null)
  const skipTarget = useRef<HTMLButtonElement>(null)
  useEffect(() => { skipTarget.current?.focus({ preventScroll: true }) }, [])
  const [brand, setBrand] = useState(false)
  const [fading, setFading] = useState(false)
  useEffect(() => {
    const el = canvas.current
    const ctx = el?.getContext('2d')
    if (!el || !ctx) { const t = window.setTimeout(onFinish, 1200); return () => window.clearTimeout(t) }
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    let width = 1, height = 1, cols = 1, rows = 1, cw = 1, ch = 1
    let frame = 0, previous = 0, elapsed = 0, last = -100
    let revealed = false, leaving = false
    // Dibujar los caracteres una sola vez en una textura auxiliar.
    const atlas = document.createElement('canvas')
    let glyphWidth = 1, glyphHeight = 1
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
      glyphWidth = Math.ceil(cw * dpr)
      glyphHeight = Math.ceil(ch * dpr)
      atlas.width = glyphWidth * GLYPHS.length
      atlas.height = glyphHeight * 2
      const glyph = atlas.getContext('2d')
      if (glyph) {
        glyph.font = font * dpr + 'px ui-monospace, Menlo, Consolas, monospace'
        glyph.textBaseline = 'middle'
        for (let i = 1; i < GLYPHS.length; i++) {
          glyph.fillStyle = COLORS[i]
          glyph.fillText(GLYPHS[i], i * glyphWidth, glyphHeight / 2)
          glyph.fillStyle = CORE_COLORS[i]
          glyph.fillText(GLYPHS[i], i * glyphWidth, glyphHeight * 1.5)
        }
      }
    }
    function paint(ms: number) {
      if (!ctx) return
      ctx.clearRect(0, 0, width, height)
      for (const p of makeAsciiFrame(ms, cols, rows, reduced)) {
        ctx.globalAlpha = p.alpha
        ctx.drawImage(atlas, p.level * glyphWidth, p.core ? glyphHeight : 0, glyphWidth, glyphHeight,
          p.col * cw, p.row * ch, cw, ch)
      }
      ctx.globalAlpha = 1
    }
    function draw(now: number) {
      if (previous && !document.hidden) elapsed += Math.min(100, Math.max(0, now - previous))
      previous = now
      if (elapsed - last >= 1000 / 30 - 2) { paint(elapsed); last = elapsed }
      if (!revealed && elapsed >= DISSOLVE_END - 1100) { revealed = true; setBrand(true) }
      if (!leaving && elapsed >= DURATION - 450) { leaving = true; setFading(true) }
      if (elapsed >= DURATION) { onFinish(); return }
      frame = window.requestAnimationFrame(draw)
    }
    resize()
    paint(0)
    frame = window.requestAnimationFrame(draw)
    const onResize = () => { resize(); paint(elapsed) }
    const onVisibility = () => { previous = 0 }
    window.addEventListener('resize', onResize)
    document.addEventListener('visibilitychange', onVisibility)
    return () => { window.cancelAnimationFrame(frame); window.removeEventListener('resize', onResize); document.removeEventListener('visibilitychange', onVisibility) }
  }, [onFinish])
  return <main className={'splash-screen' + (fading ? ' splash-screen-leaving' : '')} aria-label="Bienvenida a Técnico Experto">
    <canvas ref={canvas} className="splash-bloom" aria-hidden="true" />
    <div className={'splash-brand' + (brand ? ' splash-brand-visible' : '')}>
      <h1 aria-label="Técnico Experto">
        {['Técnico', 'Experto'].map((word, w) => <span key={word} className="splash-word" aria-hidden="true">
          {Array.from(word).map((letter, i) => <span key={i} className="splash-letter"
            style={{ animationDelay: (Math.abs((w === 0 ? i : i + 8) - 7) * 45) + 'ms' }}>{letter}</span>)}
        </span>)}
      </h1>
      <p>Asistencia industrial inteligente</p>
    </div>
    <button ref={skipTarget} type="button" className="splash-skip-area" aria-label="Omitir introducción" onClick={onFinish} />
  </main>
}
