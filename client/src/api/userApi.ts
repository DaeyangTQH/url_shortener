import { http } from './http'
import type { ApiResponse, Profile } from '../types/api'

export async function getMyProfile(): Promise<Profile> {
  const { data } = await http.get<ApiResponse<Profile>>('/api/v1/user/me')
  if (!data.responseData) {
    throw new Error(data.message ?? 'Failed to load profile')
  }
  return data.responseData
}

export async function changePassword(currentPassword: string, newPassword: string): Promise<void> {
  await http.patch('/api/v1/user/me/password', { currentPassword, newPassword })
}

export async function requestPasswordSetupCode(): Promise<void> {
  await http.post('/api/v1/user/me/password/setup/code')
}

export async function setupPassword(code: string, newPassword: string): Promise<void> {
  await http.post('/api/v1/user/me/password/setup', { code, newPassword })
}

export async function requestGoogleLinkCode(): Promise<void> {
  await http.post('/api/v1/user/me/google/link/code')
}

export async function startGoogleLink(code: string, currentPassword: string): Promise<void> {
  await http.post('/api/v1/user/me/google/link/start', { code, currentPassword }, { withCredentials: true })
}
