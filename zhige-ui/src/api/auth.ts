import { http } from '@/api/http'
import type { AuthTokenResponse, LoginPayload, RegisterPayload } from '@/types/auth'

/** 发送注册邮箱验证码（POST /api/auth/send-code） */
export async function sendVerificationCode(email: string): Promise<void> {
  await http.post<unknown, { email: string }>(
    '/auth/send-code',
    { email },
    { skipAuth: true, skipAuthRefresh: true },
  )
}

/** 用户注册（POST /api/auth/register） */
export async function register(payload: RegisterPayload): Promise<AuthTokenResponse> {
  return http.post<AuthTokenResponse, RegisterPayload>('/auth/register', payload, {
    skipAuth: true,
    skipAuthRefresh: true,
  })
}

/** 用户登录（POST /api/auth/login） */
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
