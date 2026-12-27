import { http } from '@/api/http'
import type { AuthTokenResponse, LoginPayload } from '@/types/auth'

/**
 * 站长登录（POST /api/auth/login）
 *
 * @param payload 登录凭证（账号与密码）
 * @returns 双 Token 与当前站长资料
 */
export async function login(payload: LoginPayload): Promise<AuthTokenResponse> {
  return http.post<AuthTokenResponse, LoginPayload>('/auth/login', payload, {
    skipAuth: true,
    skipAuthRefresh: true,
  })
}

/**
 * 刷新双 Token（POST /api/auth/refresh）
 *
 * @param refreshToken 当前持有的刷新令牌
 * @returns 轮换后的新双 Token 与当前站长资料
 */
export async function refreshTokens(refreshToken: string): Promise<AuthTokenResponse> {
  return http.post<AuthTokenResponse, { refreshToken: string }>(
    '/auth/refresh',
    { refreshToken },
    { skipAuth: true, skipAuthRefresh: true },
  )
}

/**
 * 退出登录并吊销 RefreshToken（POST /api/auth/logout）
 *
 * @param refreshToken 可选的待吊销刷新令牌
 */
export async function logout(refreshToken?: string): Promise<void> {
  await http.post<unknown, { refreshToken?: string }>(
    '/auth/logout',
    refreshToken ? { refreshToken } : {},
    { skipAuthRefresh: true },
  )
}
