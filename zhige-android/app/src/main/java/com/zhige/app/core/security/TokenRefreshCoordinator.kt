package com.zhige.app.core.security

import com.zhige.app.core.log.ZhiGeLog
import com.zhige.app.core.network.AuthTokenVo
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 全局 401 双 Token 单飞（Single-Flight）刷新协调器。
 *
 * 后端 `/api/auth/refresh` 采用一次性轮换机制，若并发触发多次刷新会导致旧令牌失效并误触发登出。
 * 本协调器通过协程 [Mutex] 保证同一时刻仅发起一次远端刷新，其余并发请求直接复用最新 AccessToken。
 *
 * @property tokenStorage  本地令牌存储
 * @property refreshAction 实际执行远端刷新请求的函数（入参为 refreshToken，返回新的 [AuthTokenVo]）
 */
class TokenRefreshCoordinator(
    private val tokenStorage: TokenStorage,
    private val refreshAction: suspend (refreshToken: String) -> AuthTokenVo,
) {

    private val mutex = Mutex()

    private val _sessionExpiredEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)

    /**
     * 当刷新令牌彻底失效、需要强制跳转登录页时发射的中文提示事件流。
     */
    val sessionExpiredEvents: SharedFlow<String> = _sessionExpiredEvents.asSharedFlow()

    /**
     * 在收到 401 未授权响应后尝试单飞刷新 AccessToken。
     *
     * 若在等待锁期间已有其他请求完成刷新（即本地最新 AccessToken 已不同于触发 401 的 [failedAccessToken]），
     * 则直接返回新的 AccessToken 而不再重复调用后端刷新接口。
     *
     * @param failedAccessToken 导致本次 401 的旧访问令牌（可为空）
     * @return 刷新成功后的新 AccessToken；若刷新失败或无有效 RefreshToken 则返回 `null`
     */
    suspend fun refreshAccessTokenIfNeeded(failedAccessToken: String?): String? {
        return mutex.withLock {
            val currentSession = tokenStorage.readSession()
            if (currentSession == null) {
                ZhiGeLog.w(TAG, "本地无登录态，跳过 401 自动刷新")
                return@withLock null
            }

            // 已被其他并发协程完成刷新，直接复用最新令牌
            if (!failedAccessToken.isNullOrBlank() && currentSession.accessToken != failedAccessToken) {
                ZhiGeLog.d(TAG, "检测到并发请求已完成令牌轮换，直接复用最新访问令牌")
                return@withLock currentSession.accessToken
            }

            return@withLock try {
                ZhiGeLog.i(TAG, "访问令牌已过期，开始执行单飞刷新")
                val refreshed = refreshAction(currentSession.refreshToken)
                tokenStorage.saveSession(
                    accessToken = refreshed.accessToken,
                    refreshToken = refreshed.refreshToken,
                    user = refreshed.user,
                )
                ZhiGeLog.i(TAG, "单飞刷新访问令牌成功")
                refreshed.accessToken
            } catch (ex: Exception) {
                ZhiGeLog.e(TAG, "单飞刷新令牌失败，已清空本地会话：${ex.message}", ex)
                tokenStorage.clearSession()
                _sessionExpiredEvents.tryEmit("登录状态已过期，请重新登录")
                null
            }
        }
    }

    companion object {
        private const val TAG = "知阁令牌刷新"
    }
}
