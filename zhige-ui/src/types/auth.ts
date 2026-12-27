import type { SysConfigItem } from '@/types/api'

export type { SysConfigItem }

export type UserRole = 'USER' | 'ADMIN'

/** 当前登录用户 / 管理员用户列表条目 */
export interface UserProfile {
  id: string
  username: string
  email: string
  nickname: string
  avatarUrl: string
  bio: string
  role: UserRole
  status: number
  createdAt: string
}

/** 登录 / 注册 / 刷新令牌响应 */
export interface AuthTokenResponse {
  accessToken: string
  refreshToken: string
  expiresIn: number
  user: UserProfile
}

/** 公开主页展示的知识库摘要 */
export interface PublicBookSummary {
  id: string
  slug: string
  name: string
  description: string
  coverUrl: string
  category: string
  likeCount: number
  starCount: number
  updatedAt: string
}

/** 公开个人主页信息（GET /api/public/users/{username}） */
export interface PublicUserProfile {
  id: string
  username: string
  nickname: string
  avatarUrl: string
  bio: string
  createdAt: string
  publicBookCount: number
  books: PublicBookSummary[]
}

/** 注册请求参数 */
export interface RegisterPayload {
  username: string
  email: string
  code: string
  password: string
  nickname?: string
}

/** 登录请求参数 */
export interface LoginPayload {
  account: string
  password: string
}

/** 更新个人资料请求参数 */
export interface UpdateProfilePayload {
  nickname: string
  bio?: string
  avatarUrl?: string
}

/** 修改密码请求参数 */
export interface ChangePasswordPayload {
  oldPassword: string
  newPassword: string
}

/** 管理后台用户查询参数 */
export interface AdminUserQuery {
  page?: number
  size?: number
  keyword?: string
  status?: number | null
}

/** 管理后台配置更新项 */
export interface SysConfigUpdateItem {
  configKey: string
  configValue: string
}
