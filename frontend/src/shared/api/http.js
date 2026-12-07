import axios from 'axios'

/**
 * ONE configured HTTP client for the whole app (no fetch() calls scattered around).
 * - adds the JWT to every request (request interceptor)
 * - turns every backend error into an ApiError with the server's machine-readable `code`
 *   (response interceptor), so components never parse raw axios errors.
 */
export class ApiError extends Error {
  constructor(status, code, message, fieldErrors) {
    super(message)
    this.status = status
    this.code = code
    this.fieldErrors = fieldErrors ?? {}
  }
}

const TOKEN_KEY = 'bookkaro.token'

export const tokenStore = {
  get: () => localStorage.getItem(TOKEN_KEY),
  set: (token) => localStorage.setItem(TOKEN_KEY, token),
  clear: () => localStorage.removeItem(TOKEN_KEY),
}

export const http = axios.create({ baseURL: '/api/v1', timeout: 200_000 }) // the AI may try 2 models x 60 s

http.interceptors.request.use((config) => {
  const token = tokenStore.get()
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

let onUnauthorized = () => {}
export const setUnauthorizedHandler = (handler) => { onUnauthorized = handler }

http.interceptors.response.use(
  (response) => response,
  (error) => {
    const status = error.response?.status ?? 0
    const body = error.response?.data ?? {}
    if (status === 401 && tokenStore.get()) onUnauthorized() // expired/invalid token -> sign out
    const message = body.detail ?? (status === 0 ? 'Cannot reach BookKaro. Is the backend running?' : 'Something went wrong')
    return Promise.reject(new ApiError(status, body.code ?? 'NETWORK_ERROR', message, body.errors))
  },
)

/** Small helper: unwrap `response.data`. */
export const get = (url, params) => http.get(url, { params }).then((r) => r.data)
export const post = (url, body, headers) => http.post(url, body, { headers }).then((r) => r.data)
export const put = (url, body) => http.put(url, body).then((r) => r.data)
export const del = (url) => http.delete(url).then((r) => r.data)

/** A fresh Idempotency-Key per user action (retries of the SAME action reuse it). */
export const newIdempotencyKey = () => crypto.randomUUID()
