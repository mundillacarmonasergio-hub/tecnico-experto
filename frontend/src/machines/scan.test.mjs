import assert from 'node:assert/strict'
import test from 'node:test'
import { machineUidFromQr } from './scan.ts'

const origin = 'https://tecnico.ejemplo.es'

test('acepta las URL producidas por el generador QR', () => {
  assert.equal(
    machineUidFromQr('https://tecnico.ejemplo.es/machines/PRENSA-03', origin),
    'PRENSA-03',
  )
  assert.equal(
    machineUidFromQr('http://localhost:5173/machines/TORNO-01', 'http://localhost:5173'),
    'TORNO-01',
  )
})

test('permite un UID aislado válido', () => {
  assert.equal(machineUidFromQr('  BOMBA_02  ', origin), 'BOMBA_02')
})

test('no acepta rutas ni hosts de otros sitios', () => {
  const rejected = [
    'https://sitio-malicioso.es/machines/PRENSA-03',
    'https://tecnico.ejemplo.es.evil.test/machines/PRENSA-03',
    'https://tecnico.ejemplo.es/usuarios',
    'https://tecnico.ejemplo.es/machines/',
    'https://tecnico.ejemplo.es/machines/PRENSA-03/extra',
    'http://tecnico.ejemplo.es/machines/PRENSA-03',
    'javascript:alert(1)',
  ]
  for (const value of rejected) {
    assert.throws(() => machineUidFromQr(value, origin), value)
  }
})

test('rechaza credenciales, parámetros y fragmentos', () => {
  for (const value of [
    'https://user:pass@tecnico.ejemplo.es/machines/PRENSA-03',
    'https://tecnico.ejemplo.es/machines/PRENSA-03?token=abc',
    'https://tecnico.ejemplo.es/machines/PRENSA-03#secreto',
    'https://tecnico.ejemplo.es/machines/PRENSA-03%2Fextra',
  ]) {
    assert.throws(() => machineUidFromQr(value, origin), value)
  }
})

test('rechaza identificadores mal formados y grandes', () => {
  for (const value of ['', '../admin', 'PRENSA 03', 'PRÉNSA-03', 'A'.repeat(65), 'A'.repeat(2049)]) {
    assert.throws(() => machineUidFromQr(value, origin), value)
  }
})
