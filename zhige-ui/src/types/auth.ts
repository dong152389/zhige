/** 账号角色枚举（普通用户或站长管理员） */
export type UserRole = 'USER' | 'ADMIN'

/** 当前登录站长账号信息 */
export interface UserProfile {
  id: string
  username: string
  email: string
  nickname: string
  avatarUrl: string
  bio: string
  role: UserRole
  status: number
  mustChangeCredentials?: boolean
  createdAt: string
}

/** 登录 / 刷新令牌响应 */
export interface AuthTokenResponse {
  accessToken: string
  refreshToken: string
  expiresIn: number
  user: UserProfile
}

/** 登录请求参数 */
export interface LoginPayload {
  account: string
  password: string
}

/** 更新站长资料请求参数 */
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

/** 首次登录强制修改账号、邮箱与密码请求参数 */
export interface CompleteInitialCredentialsPayload {
  currentPassword: string
  username: string
  email: string
  newPassword: string
}
