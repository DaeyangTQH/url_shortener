import axios from 'axios'
import { http } from './http'
import type { ApiResponse, AuthenticationResponse } from '../types/api'

export const GOOGLE_AUTHORIZATION_URL =
  import.meta.env.VITE_OAUTH_GOOGLE_URL ?? 'http://localhost:8080/oauth2/authorization/google'

export async function login(email: string, password: string): Promise<AuthenticationResponse> {
  const { data } = await http.post<ApiResponse<AuthenticationResponse>>('/api/v1/auth/login', {
    email,
    password,
  })
  if (!data.responseData) {
    throw new Error(data.message ?? 'Login failed')
  }
  return data.responseData
}

export async function exchangeOAuthLogin(): Promise<AuthenticationResponse> {
  const { data } = await axios.post<ApiResponse<AuthenticationResponse>>('/api/v1/auth/oauth/exchange', {}, {
    baseURL: http.defaults.baseURL,
    withCredentials: true,
  })
  if (!data.responseData) {
    throw new Error(data.message ?? 'Google sign-in did not return a session')
  }
  return data.responseData
}

export async function register(username: string, email: string, password: string): Promise<void> {
  await http.post('/api/v1/auth/register', { username, email, password })
}

export async function resendRegistrationCode(email: string): Promise<void> {
  await http.post('/api/v1/auth/register/code', { email })
}

export async function verifyRegistration(email: string, code: string, password: string): Promise<void> {
  await http.post('/api/v1/auth/register/verify', { email, code, password })
}

export async function requestPasswordReset(email: string): Promise<void> {
  await http.post('/api/v1/auth/password/reset/code', { email })
}

export async function resetPassword(email: string, code: string, newPassword: string): Promise<void> {
  await http.post('/api/v1/auth/password/reset', { email, code, newPassword })
}

export async function logout(refreshToken: string): Promise<void> {
  await http.post('/api/v1/auth/logout', { refreshToken })
}
