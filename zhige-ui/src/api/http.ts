import axios, {
  type AxiosError,
  type AxiosInstance,
  type AxiosRequestConfig,
  type InternalAxiosRequestConfig,
} from 'axios'
import { ErrorCode, type ApiResult, type AuthTokenPair } from '@/types/api'
import { buildAntiCrawlHeaders } from '@/utils/antiCrawl'

const ACCESS_TOKEN_KEY = 'zhige-access-token'
const REFRESH_TOKEN_KEY = 'zhige-refresh-token'

/** 请求扩展配置项，在 Axios 配置基础上增加鉴权与刷新控制开关 */
export interface RequestOptions extends AxiosRequestConfig {
  /** 跳过自动携带 AccessToken */
  skipAuth?: boolean
  /** 跳过 401 自动刷新（如刷新接口本身） */
  skipAuthRefresh?: boolean
}

/** 支持 401 重试标记与鉴权开关的内部 Axios 请求配置 */
interface RetriableRequestConfig extends InternalAxiosRequestConfig {
  _retry?: boolean
  skipAuth?: boolean
  skipAuthRefresh?: boolean
}

/**
 * 统一业务/网络异常封装类，承载后端业务错误码、HTTP 状态码及附加数据。
 */
export class ApiError extends Error {
  readonly code: number
  readonly status?: number
  readonly data?: unknown

  /**
   * 构造接口异常实例。
   *
   * @param message 错误提示信息
   * @param code 业务错误码（默认 INTERNAL_ERROR）
   * @param status HTTP 响应状态码
   * @param data 后端返回的附加错误数据
   */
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

/**
 * 从本地存储读取当前 AccessToken。
 *
 * @returns 访问令牌字符串，不存在时返回 null
 */
export function getAccessToken(): string | null {
  return localStorage.getItem(ACCESS_TOKEN_KEY)
}

/**
 * 从本地存储读取当前 RefreshToken。
 *
 * @returns 刷新令牌字符串，不存在时返回 null
 */
export function getRefreshToken(): string | null {
  return localStorage.getItem(REFRESH_TOKEN_KEY)
}

/**
 * 将新的双 Token 持久化写入本地存储。
 *
 * @param tokens 包含 accessToken 与 refreshToken 的令牌对
 */
export function setAuthTokens(tokens: AuthTokenPair): void {
  localStorage.setItem(ACCESS_TOKEN_KEY, tokens.accessToken)
  localStorage.setItem(REFRESH_TOKEN_KEY, tokens.refreshToken)
}

/** 清除本地存储中的双 Token */
export function clearAuthTokens(): void {
  localStorage.removeItem(ACCESS_TOKEN_KEY)
  localStorage.removeItem(REFRESH_TOKEN_KEY)
}

/** 令牌彻底失效时的回调监听器类型 */
type AuthExpiredListener = () => void
/** 双 Token 刷新成功后的回调监听器类型 */
type TokensRefreshedListener = (tokens: AuthTokenPair) => void

let authExpiredListener: AuthExpiredListener | null = null
let tokensRefreshedListener: TokensRefreshedListener | null = null

/**
 * 注册令牌彻底失效回调。
 *
 * @param listener 失效时执行的回调函数
 */
export function onAuthExpired(listener: AuthExpiredListener): void {
  authExpiredListener = listener
}

/**
 * 注册单飞刷新成功后的双 Token 同步回调。
 *
 * @param listener 刷新成功后接收新令牌对的回调函数
 */
export function onTokensRefreshed(listener: TokensRefreshedListener): void {
  tokensRefreshedListener = listener
}

/** 预配置基础路径、超时时间与默认请求头的 Axios 实例 */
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

/**
 * 使用本地 RefreshToken 调用后端刷新接口，成功后更新本地存储并通知监听器。
 *
 * @returns 刷新得到的新 AccessToken
 * @throws {ApiError} 当本地无刷新令牌或服务端拒绝刷新时抛出
 */
async function executeRefreshToken(): Promise<string> {
  const currentRefreshToken = getRefreshToken()
  if (!currentRefreshToken) {
    throw new ApiError('登录已失效，请重新登录', ErrorCode.UNAUTHORIZED, 401)
  }

  const antiCrawlHeaders = buildAntiCrawlHeaders('POST', '/api/auth/refresh')
  const response = await axios.post<ApiResult<AuthTokenPair>>(
    '/api/auth/refresh',
    { refreshToken: currentRefreshToken },
    {
      headers: {
        'Content-Type': 'application/json',
        ...antiCrawlHeaders,
      },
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

/**
 * 获取或创建单飞 Token 刷新 Promise；刷新失败时清理本地令牌并触发失效回调。
 *
 * @returns 解析为新 AccessToken 的 Promise
 */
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

/**
 * 复用全站单飞刷新机制主动刷新 AccessToken，供原生 fetch SSE 流等非 Axios 请求在 401 时调用。
 *
 * @returns 刷新得到的新 AccessToken
 * @throws {ApiError} 当本地无刷新令牌或服务端拒绝刷新时抛出
 */
export async function refreshAccessToken(): Promise<string> {
  return getOrCreateRefreshPromise()
}

axiosInstance.interceptors.request.use((config: RetriableRequestConfig) => {
  if (!config.skipAuth) {
    const accessToken = getAccessToken()
    if (accessToken) {
      config.headers.set('Authorization', `Bearer ${accessToken}`)
    }
  }
  const antiCrawlHeaders = buildAntiCrawlHeaders(
    config.method,
    config.url,
    config.baseURL || '/api',
  )
  config.headers.set('X-Zhige-Ts', antiCrawlHeaders['X-Zhige-Ts'])
  config.headers.set('X-Zhige-Nonce', antiCrawlHeaders['X-Zhige-Nonce'])
  config.headers.set('X-Zhige-Fp', antiCrawlHeaders['X-Zhige-Fp'])
  config.headers.set('X-Zhige-Sign', antiCrawlHeaders['X-Zhige-Sign'])
  return config
})

/**
 * 判断 Axios 错误是否属于鉴权失效（HTTP 401 或业务码 UNAUTHORIZED）。
 *
 * @param error 捕获的 Axios 错误对象
 * @returns 若为未认证或令牌失效错误则返回 true
 */
function isAuthExpiredError(error: AxiosError<ApiResult<unknown>>): boolean {
  const httpStatus = error.response?.status
  const bizCode = error.response?.data?.code
  return httpStatus === 401 || bizCode === ErrorCode.UNAUTHORIZED
}

/**
 * 判断请求地址是否应跳过 401 自动刷新逻辑，防止刷新或登录/登出接口产生死循环。
 *
 * @param url 请求相对路径或完整 URL
 * @returns 应跳过自动刷新时返回 true
 */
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

/**
 * 解包后端统一响应信封 `Result<T>`，并在格式异常或业务错误码非 OK 时抛出 `ApiError`。
 *
 * @param payload 后端返回的原始响应体
 * @param status HTTP 响应状态码
 * @returns 解包后的业务数据 `T`
 * @throws {ApiError} 当响应结构异常或 `code !== ErrorCode.OK` 时抛出
 */
function unwrapResult<T>(payload: ApiResult<T>, status: number): T {
  if (typeof payload !== 'object' || payload === null || !('code' in payload)) {
    throw new ApiError('服务返回格式异常', ErrorCode.INTERNAL_ERROR, status)
  }
  if (payload.code !== ErrorCode.OK) {
    throw new ApiError(payload.message || '请求处理失败', payload.code, status, payload.data)
  }
  return payload.data
}

/** 强类型 HTTP 客户端：自动解包 Result<T> 并统一处理双 Token 鉴权与刷新 */
export const http = {
  /**
   * 发起 GET 请求并解包响应数据。
   *
   * @param url 接口路径（相对于 `/api`）
   * @param config 可选请求配置
   * @returns 解包后的业务数据
   */
  async get<T>(url: string, config?: RequestOptions): Promise<T> {
    const res = await axiosInstance.get<ApiResult<T>>(url, config)
    return unwrapResult(res.data, res.status)
  },

  /**
   * 发起 POST 请求并解包响应数据。
   *
   * @param url 接口路径（相对于 `/api`）
   * @param data 可选请求体数据
   * @param config 可选请求配置
   * @returns 解包后的业务数据
   */
  async post<T, B = unknown>(url: string, data?: B, config?: RequestOptions): Promise<T> {
    const res = await axiosInstance.post<ApiResult<T>>(url, data, config)
    return unwrapResult(res.data, res.status)
  },

  /**
   * 发起 PUT 请求并解包响应数据。
   *
   * @param url 接口路径（相对于 `/api`）
   * @param data 可选请求体数据
   * @param config 可选请求配置
   * @returns 解包后的业务数据
   */
  async put<T, B = unknown>(url: string, data?: B, config?: RequestOptions): Promise<T> {
    const res = await axiosInstance.put<ApiResult<T>>(url, data, config)
    return unwrapResult(res.data, res.status)
  },

  /**
   * 发起 DELETE 请求并解包响应数据。
   *
   * @param url 接口路径（相对于 `/api`）
   * @param config 可选请求配置
   * @returns 解包后的业务数据
   */
  async delete<T>(url: string, config?: RequestOptions): Promise<T> {
    const res = await axiosInstance.delete<ApiResult<T>>(url, config)
    return unwrapResult(res.data, res.status)
  },
}
