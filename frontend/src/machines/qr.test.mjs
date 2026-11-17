import assert from 'node:assert/strict'
import test from 'node:test'
import { machineLink, isLoopbackLink } from './qr.ts'

test('genera la URL de la máquina con origen localhost', () => {
  assert.equal(machineLink('PRENSA-03', 'http://localhost:5173'), 'http://localhost:5173/machines/PRENSA-03')
})

test('genera la URL HTTPS pública sin incorporar tokens', () => {
  assert.equal(machineLink('TORNO-01', 'https://tecnico.ejemplo.es'), 'https://tecnico.ejemplo.es/machines/TORNO-01')
})

test('rechaza identificadores no permitidos', () => {
  for (const uid of ['', '../admin', 'PRENSA 03', 'PRÉNSA-03', 'x'.repeat(65)]) {
    assert.throws(() => machineLink(uid, 'http://localhost:5173'))
  }
})

test('rechaza URLs sin HTTP(S), rutas adicionales o credenciales', () => {
  for (const origin of ['javascript:alert(1)', 'https://a.com/path', 'https://a.com/?token=abc', 'https://user:pass@a.com', 'no es una URL']) {
    assert.throws(() => machineLink('PRENSA-03', origin))
  }
})

test('detecta enlaces que no funcionan desde otros dispositivos', () => {
  for (const url of ['http://localhost:5173/machines/PRENSA-03', 'http://127.0.0.1:5173/machines/PRENSA-03', 'http://[::1]:5173/machines/PRENSA-03']) {
    assert.equal(isLoopbackLink(url), true)
  }
})

test('no confunde direcciones de red o públicas con localhost', () => {
  assert.equal(isLoopbackLink('http://192.168.1.22:5173/machines/PRENSA-03'), false)
  assert.equal(isLoopbackLink('https://tecnico.ejemplo.es/machines/PRENSA-03'), false)
})
