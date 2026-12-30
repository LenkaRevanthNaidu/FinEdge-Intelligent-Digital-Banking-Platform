/**
 * The one place that talks to the backend.
 *
 * The access token lives in this variable only, never in localStorage, so a script injected into the page
 * has nothing to read there. The refresh token is an HttpOnly cookie that JavaScript cannot see at all.
 */
let accessToken = null
let onSessionChange = () => {}
let refreshing = null

const SIGNED_IN = 'finedge.signedIn' // not a secret: tells this browser's other tabs about login and logout

export class ApiError extends Error {
  constructor(status, code, message, fields = {}) {
    super(message)
    this.status = status
    this.code = code
    this.fields = fields
  }
}

/** Called with the user after a login or refresh, and with null when the session is over. */
export function watchSession(listener) {
  onSessionChange = listener
  const onStorage = (event) => {
    if (event.key === SIGNED_IN && event.newValue === null) endSession()
  }
  window.addEventListener('storage', onStorage)
  return () => {
    onSessionChange = () => {}
    window.removeEventListener('storage', onStorage)
  }
}

export const get = (path, options) => request('GET', path, undefined, options)
export const post = (path, body, options) => request('POST', path, body, options)
export const put = (path, body, options) => request('PUT', path, body, options)
export const del = (path, options) => request('DELETE', path, undefined, options)

/** Files need the Authorization header too, so a plain link to them would answer 401. */
export async function download(path) {
  const response = await sendWithToken('GET', path)
  if (!response.ok) throw await toError(response)
  return response.blob()
}

export async function login(email, password) {
  return exclusive(async () => startSession(await read(await send('POST', '/auth/login', { email, password }))))
}

export async function register(details) {
  return read(await send('POST', '/auth/register', details))
}

export async function requestPasswordReset(email) {
  const response = await send('POST', '/auth/password-reset', { email })
  if (!response.ok) throw await toError(response)
}

export async function resetPassword(token, password) {
  return read(await send('POST', '/auth/password-reset/confirm', { token, password }))
}

export async function logout() {
  await exclusive(async () => {
    const response = await send('POST', '/auth/logout')
    if (!response.ok) throw await toError(response)
    localStorage.removeItem(SIGNED_IN)
    endSession()
  })
}

/** After a page reload the token variable is empty, but the cookie may still be good. */
export async function restoreSession() {
  if (localStorage.getItem(SIGNED_IN) === null) return
  await refresh()
}

/**
 * Every refresh token works once, and using one twice looks like theft to the backend: it ends the session.
 * So requests that fail together share one refresh, and tabs take turns.
 */
function refresh() {
  refreshing ??= exclusive(async () => {
    if (localStorage.getItem(SIGNED_IN) === null) {
      endSession() // another tab logged out while this one waited for its turn
      return
    }
    const response = await send('POST', '/auth/refresh')
    if (response.status === 401) {
      localStorage.removeItem(SIGNED_IN)
      endSession()
      return
    }
    startSession(await read(response))
  }).finally(() => {
    refreshing = null
  })
  return refreshing
}

/** Browsers offer locks only on https and localhost. Elsewhere, tabs simply do not wait for each other. */
function exclusive(work) {
  return navigator.locks ? navigator.locks.request('finedge.session', work) : work()
}

function startSession(session) {
  accessToken = session.accessToken
  localStorage.setItem(SIGNED_IN, 'yes')
  onSessionChange(session.user)
  return session.user
}

function endSession() {
  accessToken = null
  onSessionChange(null)
}

async function request(method, path, body, options) {
  return read(await sendWithToken(method, path, body, options))
}

async function sendWithToken(method, path, body, options) {
  const usedToken = accessToken
  const response = await send(method, path, body, options)
  if (response.status !== 401) return response
  // 401 means the 10-minute access token ran out. The request was not carried out, so repeating it is safe.
  if (accessToken === usedToken) await refresh()
  return accessToken ? send(method, path, body, options) : response
}

async function send(method, path, body, { headers = {}, signal } = {}) {
  const init = { method, signal, headers: { ...headers } }
  if (accessToken && !path.startsWith('/auth/')) init.headers.Authorization = `Bearer ${accessToken}`
  if (body instanceof FormData) {
    init.body = body // the browser adds the multipart header itself
  } else if (body !== undefined) {
    init.headers['Content-Type'] = 'application/json'
    init.body = JSON.stringify(body)
  }
  try {
    return await fetch(`/api/v1${path}`, init)
  } catch (error) {
    if (error.name === 'AbortError') throw error
    throw new ApiError(0, 'NETWORK', 'The bank cannot be reached. Check your connection and try again.')
  }
}

async function read(response) {
  if (!response.ok) throw await toError(response)
  return response.status === 204 ? null : response.json()
}

async function toError(response) {
  const problem = await response.json().catch(() => null)
  if (!problem?.code && response.status >= 500) {
    // Not an answer from Spring Boot: the proxy in front of it could not reach it.
    return new ApiError(response.status, 'UNAVAILABLE', 'The bank is not available right now. Is the backend running?')
  }
  const fields = Object.fromEntries((problem?.errors ?? []).map((error) => [error.field, error.message]))
  return new ApiError(response.status, problem?.code, problem?.detail ?? 'Something went wrong. Try again.', fields)
}
