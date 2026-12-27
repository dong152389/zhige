import axios, {
  type AxiosError,
  type AxiosInstance,
  type AxiosRequestConfig,
  type InternalAxiosRequestConfig,
} from 'axios'
import { ErrorCode, type ApiResult, type AuthTokenPair } from '@/types/api'

const ACCESS_TOKEN_KEY = 'zhige-access-token'
const REFRESH_TOKEN_KEY = 'zhige-refresh-token'

export interface RequestOptions extends AxiosRequestConfig {
  /** 跳过自动携带 AccessToken */
  skipAuth?: boolean
  /** 跳过 401 自动刷新（如刷新接口本身） */
  skipAuthRefresh?: boolean
}

interface RetriableRequestConfig extends InternalAxiosRequestConfig {
  _retry?: boolean
  skipAuth?: boolean
  skipAuthRefresh?: boolean
}

export class ApiError extends Error {
  readonly code: number
  readonly status?: number
  readonly data?: unknown

  constructor(
    message: string,
    code: number = ErrorCode.INTERNAL_ERROR,
    status?: number,
    data?: unknown,
  ) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.status = status
    this.data = data
  }
}

export function getAccessToken(): string | null {
  return localStorage.getItem(ACCESS_TOKEN_KEY)
}

export function getRefreshToken(): string | null {
  return localStorage.getItem(REFRESH_TOKEN_KEY)
}

export function setAuthTokens(tokens: AuthTokenPair): void {
  localStorage.setItem(ACCESS_TOKEN_KEY, tokens.accessToken)
  localStorage.setItem(REFRESH_TOKEN_KEY, tokens.refreshToken)
}

export function clearAuthTokens(): void {
  localStorage.removeItem(ACCESS_TOKEN_KEY)
  localStorage.removeItem(REFRESH_TOKEN_KEY)
}

type AuthExpiredListener = () => void
type TokensRefreshedListener = (tokens: AuthTokenPair) => void

let authExpiredListener: AuthExpiredListener | null = null
let tokensRefreshedListener: TokensRefreshedListener | null = null

/** 注册令牌彻底失效回调 */
export function onAuthExpired(listener: AuthExpiredListener): void {
  authExpiredListener = listener
}

/** 同步单飞刷新后的新双 Token */
export function onTokensRefreshed(listener: TokensRefreshedListener): void {
  tokensRefreshedListener = listener
}

const axiosInstance: AxiosInstance = axios.create({
  baseURL: '/api',
  timeout: 15_000,
  headers: {
    'Content-Type': 'application/json',
  },
})

/**
 * 单飞 401 刷新：并发请求遇到 401 时复用同一个 Promise，避免重复刷新吊销令牌。
 */
let refreshPromise: Promise<string> | null = null

async function executeRefreshToken(): Promise<string> {
  const currentRefreshToken = getRefreshToken()
  if (!currentRefreshToken) {
    throw new ApiError('登录已失效，请重新登录', ErrorCode.UNAUTHORIZED, 401)
  }

  const response = await axios.post<ApiResult<AuthTokenPair>>(
    '/api/auth/refresh',
    { refreshToken: currentRefreshToken },
    {
      headers: { 'Content-Type': 'application/json' },
      timeout: 10_000,
    },
  )

  const result = response.data
  if (!result || result.code !== ErrorCode.OK || !result.data?.accessToken) {
    throw new ApiError(
      result?.message || '刷新登录状态失败',
      result?.code ?? ErrorCode.REFRESH_TOKEN_INVALID,
      401,
    )
  }

  setAuthTokens(result.data)
  tokensRefreshedListener?.(result.data)
  return result.data.accessToken
}

function getOrCreateRefreshPromise(): Promise<string> {
  if (!refreshPromise) {
    refreshPromise = executeRefreshToken()
      .catch((err: unknown) => {
        clearAuthTokens()
        authExpiredListener?.()
        throw err
      })
      .finally(() => {
        refreshPromise = null
      })
  }
  return refreshPromise
}

axiosInstance.interceptors.request.use((config: RetriableRequestConfig) => {
  if (!config.skipAuth) {
    const accessToken = getAccessToken()
    if (accessToken) {
      config.headers.set('Authorization', `Bearer ${accessToken}`)
    }
  }
  return config
})

function isAuthExpiredError(error: AxiosError<ApiResult<unknown>>): boolean {
  const httpStatus = error.response?.status
  const bizCode = error.response?.data?.code
  return httpStatus === 401 || bizCode === ErrorCode.UNAUTHORIZED
}

function shouldSkipRefreshUrl(url?: string): boolean {
  if (!url) return false
  return (
    url.includes('/auth/refresh') ||
    url.includes('/auth/login') ||
    url.includes('/auth/logout')
  )
}

axiosInstance.interceptors.response.use(
  (response) => response,
  async (error: AxiosError<ApiResult<unknown>>) => {
    const originalConfig = error.config as RetriableRequestConfig | undefined

    if (
      originalConfig &&
      !originalConfig._retry &&
      !originalConfig.skipAuthRefresh &&
      !shouldSkipRefreshUrl(originalConfig.url) &&
      isAuthExpiredError(error) &&
      getRefreshToken()
    ) {
      originalConfig._retry = true
      try {
        const nextAccessToken = await getOrCreateRefreshPromise()
        originalConfig.headers.set('Authorization', `Bearer ${nextAccessToken}`)
        return axiosInstance.request(originalConfig)
      } catch (refreshError: unknown) {
        return Promise.reject(refreshError)
      }
    }

    const payload = error.response?.data
    const message = payload?.message || error.message || '网络请求异常，请稍后重试'
    const code = payload?.code ?? error.response?.status ?? ErrorCode.INTERNAL_ERROR
    return Promise.reject(new ApiError(message, code, error.response?.status, payload?.data))
  },
)

function unwrapResult<T>(payload: ApiResult<T>, status: number): T {
  if (typeof payload !== 'object' || payload === null || !('code' in payload)) {
    throw new ApiError('服务返回格式异常', ErrorCode.INTERNAL_ERROR, status)
  }
  if (payload.code !== ErrorCode.OK) {
    throw new ApiError(payload.message || '请求处理失败', payload.code, status, payload.data)
  }
  return payload.data
}

/** 强类型 HTTP 客户端：自动解包 Result<T> */
export const http = {
  async get<T>(url: string, config?: RequestOptions): Promise<T> {
    const res = await axiosInstance.get<ApiResult<T>>(url, config)
    return unwrapResult(res.data, res.status)
  },

  async post<T, B = unknown>(url: string, data?: B, config?: RequestOptions): Promise<T> {
    const res = await axiosInstance.post<ApiResult<T>>(url, data, config)
    return unwrapResult(res.data, res.status)
  },

  async put<T, B = unknown>(url: string, data?: B, config?: RequestOptions): Promise<T> {
    const res = await axiosInstance.put<ApiResult<T>>(url, data, config)
    return unwrapResult(res.data, res.status)
  },

  async delete<T>(url: string, config?: RequestOptions): Promise<T> {
    const res = await axiosInstance.delete<ApiResult<T>>(url, config)
    return unwrapResult(res.data, res.status)
  },
}
