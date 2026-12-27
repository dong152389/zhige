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
  RegisterPayload,
  UserProfile,
} from '@/types/auth'

const USER_STORAGE_KEY = 'zhige-user'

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

export const useAuthStore = defineStore('auth', () => {
  const accessToken = ref<string | null>(getAccessToken())
  const refreshToken = ref<string | null>(getRefreshToken())
  const user = ref<UserProfile | null>(readStoredUser())
  const initialized = ref<boolean>(false)

  let pendingFetchMe: Promise<UserProfile | null> | null = null

  const isAuthenticated = computed<boolean>(() => Boolean(accessToken.value && user.value))
  const isAdmin = computed<boolean>(() => user.value?.role === 'ADMIN')

  function syncTokens(tokens: AuthTokenPair): void {
    accessToken.value = tokens.accessToken
    refreshToken.value = tokens.refreshToken
  }

  onTokensRefreshed((tokens) => {
    syncTokens(tokens)
  })

  function setUser(profile: UserProfile): void {
    user.value = profile
    writeStoredUser(profile)
  }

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

  function clearSession(): void {
    clearAuthTokens()
    accessToken.value = null
    refreshToken.value = null
    user.value = null
    writeStoredUser(null)
    initialized.value = true
  }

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
            error.status === 401 ||
            error.status === 403 ||
            error.code === ErrorCode.UNAUTHORIZED ||
            error.code === ErrorCode.REFRESH_TOKEN_INVALID ||
            error.code === ErrorCode.FORBIDDEN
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

  async function login(payload: LoginPayload): Promise<UserProfile> {
    const session = await authApi.login(payload)
    setAuthSession(session)
    return session.user
  }

  async function register(payload: RegisterPayload): Promise<UserProfile> {
    const session = await authApi.register(payload)
    setAuthSession(session)
    return session.user
  }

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
    setAuthSession,
    setUser,
    fetchMe,
    login,
    register,
    logout,
    clearSession,
  }
})
