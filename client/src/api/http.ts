import axios, { type AxiosError, type InternalAxiosRequestConfig } from 'axios'
import type { ApiResponse, AuthenticationResponse, ErrorResponse } from '../types/api'
import { clearTokens, getAccessToken, getRefreshToken, getSessionEpoch, setTokens } from '../lib/authStorage'

type SessionRequest = InternalAxiosRequestConfig & { _sessionEpoch?: number; _retry?: boolean }

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080'

export const http = axios.create({
  baseURL: API_BASE_URL,
  headers: { 'Content-Type': 'application/json' },
})

http.interceptors.request.use((config: SessionRequest) => {
  const epoch = getSessionEpoch()
  if (config._retry && config._sessionEpoch !== epoch) {
    throw new axios.CanceledError('Session changed')
  }
  config._sessionEpoch = epoch

  const token = getAccessToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

let refreshFlight: { epoch: number; promise: Promise<boolean> } | undefined

async function refreshAccessToken(epoch: number): Promise<boolean> {
  const refreshToken = getRefreshToken()
  if (!refreshToken) return false

  try {
    const { data } = await axios.post<ApiResponse<AuthenticationResponse>>(
      `${API_BASE_URL}/api/v1/auth/refresh`,
      { refreshToken },
    )
    const auth = data.responseData
    if (!auth?.accessToken || !auth.refreshToken || epoch !== getSessionEpoch()) {
      return false
    }
    setTokens(auth.accessToken, auth.refreshToken)
    return true
  } catch {
    return false
  }
}

http.interceptors.response.use(
  (response) => response,
  async (error: AxiosError<ErrorResponse>) => {
    const original: SessionRequest | undefined = error.config
    const epoch = original?._sessionEpoch
    if (error.response?.status !== 401 || !original || original._retry
      || epoch === undefined || epoch !== getSessionEpoch() || original.url?.includes('/api/v1/auth/')) {
      return Promise.reject(error)
    }

    original._retry = true
    if (refreshFlight?.epoch !== epoch) {
      const promise = refreshAccessToken(epoch).finally(() => {
        if (refreshFlight?.epoch === epoch) refreshFlight = undefined
      })
      refreshFlight = { epoch, promise }
    }

    const refreshed = await refreshFlight.promise
    if (epoch !== getSessionEpoch()) return Promise.reject(error)
    if (!refreshed) {
      clearTokens()
      window.location.assign('/login')
      return Promise.reject(error)
    }

    return http(original)
  },
)

export function getErrorMessage(error: unknown, fallback = 'Something went wrong'): string {
  if (axios.isAxiosError<ErrorResponse>(error)) {
    return error.response?.data?.message ?? error.message ?? fallback
  }
  if (error instanceof Error) {
    return error.message
  }
  return fallback
}
