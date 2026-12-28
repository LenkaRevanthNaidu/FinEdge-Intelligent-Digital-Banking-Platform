import { beforeEach, describe, expect, it, vi } from 'vitest'

const user = { id: 'u1', email: 'asha@example.com', roles: ['CUSTOMER'] }
const json = (status, body) => new Response(JSON.stringify(body), { status })
const session = (token) => json(200, { accessToken: token, user })
const expired = () => json(401, { code: 'UNAUTHENTICATED', detail: 'Log in to continue.' })

let client
let listener

beforeEach(async () => {
  localStorage.clear()
  vi.resetModules() // the token lives in a module variable, so every test needs a fresh module
  client = await import('./client.js')
  listener = vi.fn()
  client.watchSession(listener)
})

/** Answers by path. Each entry is a function of the request's Authorization header. */
function serve(routes) {
  const fetch = vi.fn(async (url, init) => routes[url.replace('/api/v1', '')](init.headers.Authorization, init))
  vi.stubGlobal('fetch', fetch)
  return (path) => fetch.mock.calls.filter(([url]) => url === `/api/v1${path}`)
}

describe('session', () => {
  it('refreshes once when several requests fail together, then repeats them', async () => {
    const accounts = (token) => (token === 'Bearer new' ? json(200, ['ok']) : expired())
    const calls = serve({
      '/auth/login': () => session('old'), '/auth/refresh': () => session('new'), '/a': accounts, '/b': accounts,
    })
    await client.login('asha@example.com', 'secret')

    expect(await Promise.all([client.get('/a'), client.get('/b')])).toEqual([['ok'], ['ok']])
    expect(calls('/auth/refresh')).toHaveLength(1)
  })

  it('repeats a transfer with the same idempotency key', async () => {
    const calls = serve({
      '/auth/login': () => session('old'), '/auth/refresh': () => session('new'),
      '/transfers': (token) => (token === 'Bearer new' ? json(201, { amount: '5.00' }) : expired()),
    })
    await client.login('asha@example.com', 'secret')
    await client.post('/transfers', { amount: '5.00' }, { headers: { 'Idempotency-Key': 'key-12345' } })

    expect(calls('/transfers').map(([, init]) => init.headers['Idempotency-Key'])).toEqual(['key-12345', 'key-12345'])
  })

  it('ends when the refresh token is refused', async () => {
    serve({ '/auth/login': () => session('old'), '/auth/refresh': expired, '/a': expired })
    await client.login('asha@example.com', 'secret')

    await expect(client.get('/a')).rejects.toMatchObject({ status: 401 })
    expect(listener).toHaveBeenLastCalledWith(null)
  })

  it('survives a backend that is down during the refresh', async () => {
    serve({ '/auth/login': () => session('old'), '/auth/refresh': () => new Response('', { status: 502 }), '/a': expired })
    await client.login('asha@example.com', 'secret')

    await expect(client.get('/a')).rejects.toMatchObject({ code: 'UNAVAILABLE' })
    expect(listener).not.toHaveBeenCalledWith(null)
  })

  it('ends when another tab logs out', async () => {
    serve({ '/auth/login': () => session('old') })
    await client.login('asha@example.com', 'secret')
    window.dispatchEvent(new StorageEvent('storage', { key: 'finedge.signedIn', newValue: null }))

    expect(listener).toHaveBeenLastCalledWith(null)
  })

  it('never writes the token to browser storage', async () => {
    serve({ '/auth/login': () => session('very-secret-token') })
    await client.login('asha@example.com', 'secret')

    expect(JSON.stringify({ ...localStorage, ...sessionStorage })).not.toContain('very-secret-token')
  })
})

it('turns form errors into messages per field', async () => {
  serve({
    '/auth/register': () => json(400, {
      code: 'VALIDATION_FAILED', detail: 'Some fields are not valid.', errors: [{ field: 'phone', message: 'must be 8 to 15 digits' }],
    }),
  })
  await expect(client.register({})).rejects.toMatchObject({
    code: 'VALIDATION_FAILED', fields: { phone: 'must be 8 to 15 digits' },
  })
})
