import { http } from '@/api/http'
import type {
  AuthTokenResponse,
  ChangePasswordPayload,
  CompleteInitialCredentialsPayload,
  UpdateProfilePayload,
  UserProfile,
} from '@/types/auth'

/**
 * 获取当前站长资料（GET /api/users/me）
 *
 * @returns 当前登录站长的公开资料信息
 */
export async function getCurrentUser(): Promise<UserProfile> {
  return http.get<UserProfile>('/users/me')
}

/**
 * 更新站长资料（PUT /api/users/me）
 *
 * @param payload 昵称、简介与头像地址更新参数
 * @returns 更新后的站长资料
 */
export async function updateProfile(payload: UpdateProfilePayload): Promise<UserProfile> {
  return http.put<UserProfile, UpdateProfilePayload>('/users/me', payload)
}

/**
 * 修改站长密码并吊销旧 RefreshToken（PUT /api/users/me/password）
 *
 * @param payload 原密码与新密码
 */
export async function changePassword(payload: ChangePasswordPayload): Promise<void> {
  await http.put<unknown, ChangePasswordPayload>('/users/me/password', payload, {
    skipAuthRefresh: true,
  })
}

/**
 * 完成首次登录后的强制账号、邮箱与密码修改，并获取重新签发的双 Token 会话（PUT /api/users/me/initial-credentials）
 *
 * @param payload 当前密码、新用户名、新邮箱与新密码
 * @returns 更新凭证后的最新双 Token 与站长资料
 */
export async function completeInitialCredentials(
  payload: CompleteInitialCredentialsPayload,
): Promise<AuthTokenResponse> {
  return http.put<AuthTokenResponse, CompleteInitialCredentialsPayload>(
    '/users/me/initial-credentials',
    payload,
    { skipAuthRefresh: true },
  )
}
