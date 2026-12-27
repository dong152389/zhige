import { http } from '@/api/http'
import type {
  ChangePasswordPayload,
  UpdateProfilePayload,
  UserProfile,
} from '@/types/auth'

/** 获取当前站长资料（GET /api/users/me） */
export async function getCurrentUser(): Promise<UserProfile> {
  return http.get<UserProfile>('/users/me')
}

/** 更新站长资料（PUT /api/users/me） */
export async function updateProfile(payload: UpdateProfilePayload): Promise<UserProfile> {
  return http.put<UserProfile, UpdateProfilePayload>('/users/me', payload)
}

/** 修改站长密码并吊销旧 RefreshToken（PUT /api/users/me/password） */
export async function changePassword(payload: ChangePasswordPayload): Promise<void> {
  await http.put<unknown, ChangePasswordPayload>('/users/me/password', payload, {
    skipAuthRefresh: true,
  })
}
