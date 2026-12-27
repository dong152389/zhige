/** 后端统一响应信封（对应 docs/TECH_SPEC.md 5.1） */
export interface ApiResult<T> {
  code: number
  message: string
  data: T
  timestamp: number
}

/** 业务错误码常量 */
export const ErrorCode = {
  OK: 0,
  BAD_REQUEST: 40001,
  UNAUTHORIZED: 40101,
  REFRESH_TOKEN_INVALID: 40102,
  FORBIDDEN: 40301,
  BOOK_PASSWORD_REQUIRED: 40302,
  REGISTRATION_DISABLED: 40303,
  NOT_FOUND: 40401,
  RATE_LIMITED: 42901,
  INTERNAL_ERROR: 50000,
} as const

export type ErrorCodeValue = (typeof ErrorCode)[keyof typeof ErrorCode]

/** 双 Token 响应结构（M1 认证接口契约） */
export interface AuthTokenPair {
  accessToken: string
  refreshToken: string
  expiresIn?: number
}

/** 健康检查响应结构（GET /api/health） */
export interface HealthPayload {
  app?: string
  status: string
  searchProvider?: string
  storageProvider?: string
  timestamp?: string | number
}

/** 通用分页响应结构 */
export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}

/** 系统全局配置项（对应 sys_config 表） */
export interface SysConfigItem {
  configKey: string
  configValue: string
  description: string
  updatedAt?: string
}
