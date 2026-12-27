import { http } from '@/api/http'
import type { AuthTokenResponse, LoginPayload } from '@/types/auth'

/** 站长登录（POST /api/auth/login） */
export async function login(payload: LoginPayload): Promise<AuthTokenResponse> {
  return http.post<AuthTokenResponse, LoginPayload>('/auth/login', payload, {
    skipAuth: true,
    skipAuthRefresh: true,
  })
}

/** 刷新双 Token（POST /api/auth/refresh） */
export async function refreshTokens(refreshToken: string): Promise<AuthTokenResponse> {
  return http.post<AuthTokenResponse, { refreshToken: string }>(
    '/auth/refresh',
    { refreshToken },
    { skipAuth: true, skipAuthRefresh: true },
  )
}

/** 退出登录并吊销 RefreshToken（POST /api/auth/logout） */
export async function logout(refreshToken?: string): Promise<void> {
  await http.post<unknown, { refreshToken?: string }>(
    '/auth/logout',
    refreshToken ? { refreshToken } : {},
    { skipAuthRefresh: true },
  )
}
