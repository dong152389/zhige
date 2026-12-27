import { http } from '@/api/http'
import type {
  ChangePasswordPayload,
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
