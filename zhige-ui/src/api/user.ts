import { http } from '@/api/http'
import type {
  ChangePasswordPayload,
  PublicUserProfile,
  UpdateProfilePayload,
  UserProfile,
} from '@/types/auth'

/** 获取当前登录用户信息（GET /api/users/me） */
export async function getCurrentUser(): Promise<UserProfile> {
  return http.get<UserProfile>('/users/me')
}

/** 更新当前用户资料（PUT /api/users/me） */
export async function updateProfile(payload: UpdateProfilePayload): Promise<UserProfile> {
  return http.put<UserProfile, UpdateProfilePayload>('/users/me', payload)
}

/** 修改当前用户密码（PUT /api/users/me/password） */
export async function changePassword(payload: ChangePasswordPayload): Promise<void> {
  await http.put<unknown, ChangePasswordPayload>('/users/me/password', payload, {
    skipAuthRefresh: true,
  })
}

/** 获取公开个人主页及公开知识库列表（GET /api/public/users/{username}） */
export async function getPublicUserProfile(username: string): Promise<PublicUserProfile> {
  return http.get<PublicUserProfile>(`/public/users/${encodeURIComponent(username)}`, {
    skipAuthRefresh: true,
  })
}
