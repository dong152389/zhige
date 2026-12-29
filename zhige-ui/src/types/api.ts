/** 后端统一响应信封 */
export interface ApiResult<T> {
  code: number
  message: string
  data: T
  timestamp: number
}

/** 分页响应结构（与后端 PageVO 对应） */
export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}

/** 业务错误码常量 */
export const ErrorCode = {
  OK: 0,
  BAD_REQUEST: 40001,
  UNAUTHORIZED: 40101,
  REFRESH_TOKEN_INVALID: 40102,
  FORBIDDEN: 40301,
  CREDENTIALS_CHANGE_REQUIRED: 40306,
  ANTI_CRAWL_BLOCKED: 40307,
  ANTI_CRAWL_IP_BANNED: 40308,
  ANTI_CRAWL_SIGNATURE_INVALID: 40309,
  ANTI_CRAWL_REPLAY_DETECTED: 40310,
  NOT_FOUND: 40401,
  RATE_LIMITED: 42901,
  INTERNAL_ERROR: 50000,
} as const

/** 业务错误码取值联合类型 */
export type ErrorCodeValue = (typeof ErrorCode)[keyof typeof ErrorCode]

/** 双 Token 响应结构 */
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
