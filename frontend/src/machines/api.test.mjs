import test from 'node:test'
import assert from 'node:assert/strict'

const { getMachine, parseMachine, validMachineUid, MachineApiError } = await import('./api.ts')
const sample = {
  uid: 'PRENSA-03', name: 'Prensa hidráulica 3', model: 'PH-200',
  manufacturer: 'Fabricante Demo', location: 'Nave 1',
  installDate: '2018-03-12', lastMaintenance: '2026-08-20', active: true,
}

function mockFetch(impl) {
  const original = globalThis.fetch
  globalThis.fetch = impl
  return () => { globalThis.fetch = original }
}

test('valida correctamente los identificadores de máquina', () => {
  assert.equal(validMachineUid('PRENSA-03'), true)
  assert.equal(validMachineUid('TORNO_01'), true)
  assert.equal(validMachineUid('../admin'), false)
  assert.equal(validMachineUid(''), false)
  assert.equal(validMachineUid('a'.repeat(65)), false)
})

test('interpreta la ficha real de la API y conserva todos sus campos', () => {
  assert.deepEqual(parseMachine(sample), sample)
  assert.equal(parseMachine({ ...sample, location: null }).location, null)
})

test('GET /api/machines/PRENSA-03 envía la cabecera Bearer', async () => {
  const restore = mockFetch(async (path, init) => {
    assert.equal(path, '/api/machines/PRENSA-03')
    assert.equal(init.method, 'GET')
    assert.equal(init.headers.Authorization, 'Bearer jwt-ejemplo')
    assert.equal(init.cache, 'no-store')
    return Response.json(sample)
  })
  try {
    const machine = await getMachine('PRENSA-03', 'jwt-ejemplo', async () => null)
    assert.equal(machine.name, 'Prensa hidráulica 3')
  } finally { restore() }
})

test('401 renueva el JWT una vez y reintenta la petición', async () => {
  const tokens = []
  const restore = mockFetch(async (_path, init) => {
    tokens.push(init.headers.Authorization)
    return tokens.length === 1
      ? new Response(null, { status: 401 })
      : Response.json(sample)
  })
  try {
    await getMachine('PRENSA-03', 'jwt-antiguo', async () => 'jwt-nuevo')
    assert.deepEqual(tokens, ['Bearer jwt-antiguo', 'Bearer jwt-nuevo'])
  } finally { restore() }
})

test('404 de máquina inexistente muestra error específico', async () => {
  const restore = mockFetch(async () => new Response(null, { status: 404 }))
  try {
    await assert.rejects(getMachine('NO-EXISTE', 'jwt', async () => null), error =>
      error instanceof MachineApiError && error.code === 'not-found')
  } finally { restore() }
})

test('si la sesión ha caducado y falla el refresh se indica explícitamente', async () => {
  const restore = mockFetch(async () => new Response(null, { status: 401 }))
  try {
    await assert.rejects(getMachine('PRENSA-03', 'jwt', async () => null), error =>
      error instanceof MachineApiError && error.code === 'session-expired')
  } finally { restore() }
})
