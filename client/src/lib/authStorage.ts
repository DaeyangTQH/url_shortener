import { queryClient } from './queryClient'

const ACCESS_TOKEN_KEY = 'us_access_token'
const REFRESH_TOKEN_KEY = 'us_refresh_token'
let sessionEpoch = 0

export function getSessionEpoch(): number {
  return sessionEpoch
}

export function getAccessToken(): string | null {
  return localStorage.getItem(ACCESS_TOKEN_KEY)
}

export function getRefreshToken(): string | null {
  return localStorage.getItem(REFRESH_TOKEN_KEY)
}

export function setTokens(accessToken: string, refreshToken: string): void {
  localStorage.setItem(ACCESS_TOKEN_KEY, accessToken)
  localStorage.setItem(REFRESH_TOKEN_KEY, refreshToken)
}

function resetSessionCache(): void {
  sessionEpoch++
  queryClient.clear()
}

export function startSession(accessToken: string, refreshToken: string): void {
  setTokens(accessToken, refreshToken)
  resetSessionCache()
}

export function clearTokens(): void {
  localStorage.removeItem(ACCESS_TOKEN_KEY)
  localStorage.removeItem(REFRESH_TOKEN_KEY)
  resetSessionCache()
}

export function isAuthenticated(): boolean {
  return Boolean(getAccessToken())
}
