import test from 'node:test'
import assert from 'node:assert/strict'
const { incidentRequest, IncidentApiError } = await import('./api.ts')

function mockFetch(implementation) {
  const original = globalThis.fetch
  globalThis.fetch = implementation
  return () => { globalThis.fetch = original }
}

test('envía POST autenticado para crear incidencia', async () => {
  const restore = mockFetch(async (path, options) => {
    assert.equal(path, '/api/machines/PRENSA-03/incidents')
    assert.equal(options.method, 'POST')
    assert.equal(options.headers.Authorization, 'Bearer token')
    assert.deepEqual(JSON.parse(options.body), { symptomText: 'Ruido' })
    return Response.json({ id: '123' }, { status: 201 })
  })
  try {
    assert.equal((await incidentRequest('/api/machines/PRENSA-03/incidents', 'token', async () => null, 'POST', { symptomText: 'Ruido' })).id, '123')
  } finally { restore() }
})

test('renueva JWT al recibir 401 y reintenta', async () => {
  const observed = []
  const restore = mockFetch(async (_path, options) => {
    observed.push(options.headers.Authorization)
    return observed.length === 1 ? new Response(null, { status: 401 }) : Response.json({ content: [] })
  })
  try {
    await incidentRequest('/api/incidents', 'anterior', async () => 'nuevo')
    assert.deepEqual(observed, ['Bearer anterior', 'Bearer nuevo'])
  } finally { restore() }
})

test('no oculta 403 del backend', async () => {
  const restore = mockFetch(async () => Response.json({ detail: 'Acceso denegado' }, { status: 403 }))
  try {
    await assert.rejects(incidentRequest('/api/incidents', 'token', async () => null),
      error => error instanceof IncidentApiError && error.status === 403)
  } finally { restore() }
})
