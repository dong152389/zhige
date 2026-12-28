import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import * as authApi from '@/api/auth'
import {
  ApiError,
  clearAuthTokens,
  getAccessToken,
  getRefreshToken,
  onTokensRefreshed,
  setAuthTokens,
} from '@/api/http'
import { getCurrentUser } from '@/api/user'
import { ErrorCode, type AuthTokenPair } from '@/types/api'
import type {
  AuthTokenResponse,
  LoginPayload,
  UserProfile,
} from '@/types/auth'

/** 本地缓存站长资料的 storage 键名 */
const USER_STORAGE_KEY = 'zhige-user'

/**
 * 从本地存储安全读取并校验缓存的站长资料。
 *
 * @returns 校验通过的站长资料对象，不存在或损坏时返回 null
 */
function readStoredUser(): UserProfile | null {
  try {
    const raw = localStorage.getItem(USER_STORAGE_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as unknown
    if (
      typeof parsed === 'object' &&
      parsed !== null &&
      'id' in parsed &&
      'username' in parsed &&
      'role' in parsed
    ) {
      return parsed as UserProfile
    }
  } catch {
    // 忽略损坏的本地缓存
  }
  return null
}

/**
 * 将站长资料写入或从本地存储移除。
 *
 * @param profile 待缓存的站长资料；传 null 表示清除缓存
 */
function writeStoredUser(profile: UserProfile | null): void {
  try {
    if (profile) {
      localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(profile))
    } else {
      localStorage.removeItem(USER_STORAGE_KEY)
    }
  } catch {
    // 忽略存储配额或隐私模式异常
  }
}

/**
 * 站长认证状态 Store，统一管理双 Token、登录态校验、资料缓存及登录登出流程。
 */
export const useAuthStore = defineStore('auth', () => {
  const accessToken = ref<string | null>(getAccessToken())
  const refreshToken = ref<string | null>(getRefreshToken())
  const user = ref<UserProfile | null>(readStoredUser())
  const initialized = ref<boolean>(false)

  let pendingFetchMe: Promise<UserProfile | null> | null = null

  const isAuthenticated = computed<boolean>(() => Boolean(accessToken.value && user.value))
  const isAdmin = computed<boolean>(() => user.value?.role === 'ADMIN')
  const mustChangeCredentials = computed<boolean>(() =>
    Boolean(isAuthenticated.value && user.value?.mustChangeCredentials),
  )

  /**
   * 同步 HTTP 层单飞刷新后的新双 Token 到响应式状态。
   *
   * @param tokens 最新签发的令牌对
   */
  function syncTokens(tokens: AuthTokenPair): void {
    accessToken.value = tokens.accessToken
    refreshToken.value = tokens.refreshToken
  }

  onTokensRefreshed((tokens) => {
    syncTokens(tokens)
  })

  /**
   * 更新当前站长资料并持久化到本地存储。
   *
   * @param profile 最新站长资料
   */
  function setUser(profile: UserProfile): void {
    user.value = profile
    writeStoredUser(profile)
  }

  /**
   * 写入完整的登录/刷新会话信息并标记认证状态已初始化。
   *
   * @param session 后端返回的双 Token 与站长资料
   */
  function setAuthSession(session: AuthTokenResponse): void {
    setAuthTokens({
      accessToken: session.accessToken,
      refreshToken: session.refreshToken,
      expiresIn: session.expiresIn,
    })
    accessToken.value = session.accessToken
    refreshToken.value = session.refreshToken
    setUser(session.user)
    initialized.value = true
  }

  /** 清除本地令牌、用户信息及响应式登录态，并标记已初始化 */
  function clearSession(): void {
    clearAuthTokens()
    accessToken.value = null
    refreshToken.value = null
    user.value = null
    writeStoredUser(null)
    initialized.value = true
  }

  /**
   * 向服务端拉取当前站长资料以确认登录态（并发调用自动合并为单次请求）。
   *
   * @param force 是否忽略已初始化缓存强制刷新
   * @returns 当前登录站长资料，未登录或令牌失效时返回 null
   */
  async function fetchMe(force = false): Promise<UserProfile | null> {
    if (!accessToken.value && !refreshToken.value) {
      clearSession()
      return null
    }
    if (initialized.value && user.value && !force) {
      return user.value
    }
    if (pendingFetchMe) {
      return pendingFetchMe
    }

    pendingFetchMe = getCurrentUser()
      .then((profile) => {
        setUser(profile)
        initialized.value = true
        return profile
      })
      .catch((error: unknown) => {
        if (error instanceof ApiError) {
          const isAuthInvalid =
            error.code !== ErrorCode.CREDENTIALS_CHANGE_REQUIRED &&
            (error.status === 401 ||
              error.status === 403 ||
              error.code === ErrorCode.UNAUTHORIZED ||
              error.code === ErrorCode.REFRESH_TOKEN_INVALID ||
              error.code === ErrorCode.FORBIDDEN)
          if (isAuthInvalid) {
            clearSession()
            return null
          }
        }
        initialized.value = true
        return user.value
      })
      .finally(() => {
        pendingFetchMe = null
      })

    return pendingFetchMe
  }

  /**
   * 执行站长登录并建立本地会话。
   *
   * @param payload 登录账号与密码
   * @returns 登录成功的站长资料
   */
  async function login(payload: LoginPayload): Promise<UserProfile> {
    const session = await authApi.login(payload)
    setAuthSession(session)
    return session.user
  }

  /** 退出登录：尝试吊销服务端刷新令牌，并无条件清理本地会话 */
  async function logout(): Promise<void> {
    const tokenToRevoke = refreshToken.value ?? undefined
    try {
      if (accessToken.value || tokenToRevoke) {
        await authApi.logout(tokenToRevoke)
      }
    } catch {
      // 即便服务端退出接口失败，也必须清理本地登录态
    } finally {
      clearSession()
    }
  }

  return {
    accessToken,
    refreshToken,
    user,
    initialized,
    isAuthenticated,
    isAdmin,
    mustChangeCredentials,
    setAuthSession,
    setUser,
    fetchMe,
    login,
    logout,
    clearSession,
  }
})
