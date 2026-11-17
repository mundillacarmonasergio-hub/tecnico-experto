import test from 'node:test'
import assert from 'node:assert/strict'

// Tests reales del cliente API, sin tocar el backend ni usar contraseñas.
// Node 26 puede importar el TypeScript del proyecto con type stripping.
let serial = 0
function api() {
  serial += 1
  return import(`./api.ts?test=${serial}`)
}

function setup({ onPost } = {}) {
  const oldNavigator = Object.getOwnPropertyDescriptor(globalThis, 'navigator')
  const oldFetch = globalThis.fetch
  let queue = Promise.resolve()
  let requestCount = 0
  const observed = []

  Object.defineProperty(globalThis, 'navigator', {
    configurable: true,
    value: {
      locks: {
        request(name, options, action) {
          assert.equal(name, 'tecnico-experto-auth-cookie')
          assert.equal(options.mode, 'exclusive')
          const next = queue.then(action)
          queue = next.then(() => undefined, () => undefined)
          return next
        },
      },
    },
  })

  globalThis.fetch = async (url, options = {}) => {
    const path = String(url)
    observed.push({ path, options })
    if (path.endsWith('/csrf')) {
      return Response.json({ token: 'csrf-ejemplo' })
    }
    requestCount++
    assert.equal(options.method, 'POST')
    assert.equal(options.credentials, 'same-origin')
    assert.equal(options.headers['X-XSRF-TOKEN'], 'csrf-ejemplo')
    assert.equal(options.cache, 'no-store')
    if (onPost) return onPost(path, options)
    return Response.json({ accessToken: `jwt-${requestCount}`, expiresIn: 900 })
  }

  return {
    observed,
    posts: () => requestCount,
    restore() {
      globalThis.fetch = oldFetch
      if (oldNavigator) {
        Object.defineProperty(globalThis, 'navigator', oldNavigator)
      } else {
        delete globalThis.navigator
      }
    },
  }
}

test('login: envía JSON y CSRF, y recibe solamente un JWT', async () => {
  const mock = setup()
  try {
    const client = await api()
    const result = await client.login('admin', 'clave-falsa-de-test')
    assert.deepEqual(result, { accessToken: 'jwt-1', expiresIn: 900 })
    assert.equal(mock.observed[1].path, '/api/auth/browser/login')
    assert.deepEqual(JSON.parse(mock.observed[1].options.body), {
      username: 'admin', password: 'clave-falsa-de-test',
    })
  } finally { mock.restore() }
})

test('doble renovación en una pestaña: una sola petición POST', async () => {
  const mock = setup()
  try {
    const client = await api()
    const [first, second] = await Promise.all([
      client.refreshSession(), client.refreshSession(),
    ])
    assert.deepEqual(first, second)
    assert.equal(mock.posts(), 1)
  } finally { mock.restore() }
})

test('dos pestañas: los refresh rotatorios no se solapan', async () => {
  let cookie = 'r1'
  const used = new Set()
  let overlapping = 0
  let maximumOverlapping = 0
  const mock = setup({
    async onPost(path) {
      assert.equal(path, '/api/auth/browser/refresh')
      const presented = cookie
      overlapping += 1
      maximumOverlapping = Math.max(maximumOverlapping, overlapping)
      await new Promise((resolve) => setTimeout(resolve, 15))
      overlapping -= 1
      if (used.has(presented)) return new Response(null, { status: 401 })
      used.add(presented)
      cookie = `r${used.size + 1}`
      return Response.json({ accessToken: `jwt-${used.size}`, expiresIn: 900 })
    },
  })
  try {
    const tabA = await api()
    const tabB = await api()
    const [a, b] = await Promise.all([tabA.refreshSession(), tabB.refreshSession()])
    assert.equal(a.accessToken, 'jwt-1')
    assert.equal(b.accessToken, 'jwt-2')
    assert.equal(maximumOverlapping, 1)
    assert.equal(cookie, 'r3')
  } finally { mock.restore() }
})

test('logout: petición protegida por CSRF, sin tokens en el cuerpo', async () => {
  const mock = setup({
    onPost(path, options) {
      assert.equal(path, '/api/auth/browser/logout')
      assert.equal(options.body, '{}')
      return new Response(null, { status: 204 })
    },
  })
  try {
    const client = await api()
    await client.logoutSession()
    assert.equal(mock.posts(), 1)
  } finally { mock.restore() }
})

test('si el navegador no soporta Web Locks, se rechaza sin utilizar cookies', async () => {
  const mock = setup()
  try {
    Object.defineProperty(globalThis, 'navigator', {
      configurable: true,
      value: {},
    })
    const client = await api()
    await assert.rejects(client.refreshSession(), /no admite la coordinación segura/)
    assert.equal(mock.observed.length, 0)
  } finally { mock.restore() }
})

test('401 de refresh: se propaga como error de sesión no válida', async () => {
  const mock = setup({
    onPost() { return new Response(null, { status: 401 }) },
  })
  try {
    const client = await api()
    await assert.rejects(client.refreshSession(), /Credenciales o sesión no válidas/)
  } finally { mock.restore() }
})
