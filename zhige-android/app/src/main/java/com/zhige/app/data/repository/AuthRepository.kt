package com.zhige.app.data.repository

import com.zhige.app.core.log.ZhiGeLog
import com.zhige.app.core.network.ApiException
import com.zhige.app.core.network.AuthTokenVo
import com.zhige.app.core.network.ChangePasswordRequest
import com.zhige.app.core.network.InitialCredentialsRequest
import com.zhige.app.core.network.LoginRequest
import com.zhige.app.core.network.LogoutRequest
import com.zhige.app.core.network.SiteInfoVo
import com.zhige.app.core.network.UpdateProfileRequest
import com.zhige.app.core.network.UserProfileVo
import com.zhige.app.core.network.ZhiGeApiService
import com.zhige.app.core.network.requireData
import com.zhige.app.core.network.requireSuccess
import com.zhige.app.core.security.StoredSession
import com.zhige.app.core.security.TokenStorage
import kotlinx.coroutines.flow.Flow
import retrofit2.HttpException

/**
 * 认证与个人账号仓库，统一封装登录、登出、首次登录强制改密、资料更新与改密操作。
 *
 * @property apiService   门户 REST API 服务
 * @property tokenStorage 本地加密令牌存储器
 */
class AuthRepository(
    private val apiService: ZhiGeApiService,
    private val tokenStorage: TokenStorage,
) {

    /**
     * 观察本地持久化登录态变化。
     */
    val sessionFlow: Flow<StoredSession?> = tokenStorage.sessionFlow

    /**
     * 获取登录页展示所需的最小站点品牌信息（未登录也可安全访问）。
     *
     * @return 站点基础信息，网络失败时返回默认品牌信息
     */
    suspend fun fetchPublicSiteInfo(): SiteInfoVo {
        return runCatching { apiService.getSiteInfo().requireData() }
            .onFailure { ZhiGeLog.w(TAG, "获取站点基础信息失败，将使用默认品牌名：${it.message}") }
            .getOrElse { SiteInfoVo(title = "知阁", tagline = "个人笔记与技术知识库") }
    }

    /**
     * 使用用户名或邮箱及密码登录，成功后加密持久化双 Token 与用户资料。
     *
     * @param account  用户名或邮箱
     * @param password 登录密码
     * @return 登录成功后的双 Token 与用户资料
     * @throws ApiException 凭证错误或网络异常时抛出
     */
    suspend fun login(account: String, password: String): AuthTokenVo {
        val vo = executeApi {
            apiService.login(LoginRequest(account = account.trim(), password = password)).requireData()
        }
        tokenStorage.saveSession(
            accessToken = vo.accessToken,
            refreshToken = vo.refreshToken,
            user = vo.user,
        )
        ZhiGeLog.i(TAG, "用户 [${vo.user.username}] 登录成功")
        return vo
    }

    /**
     * 刷新并拉取当前登录用户的最新资料，同步更新本地加密缓存。
     *
     * @return 最新用户资料
     */
    suspend fun refreshMe(): UserProfileVo {
        val user = executeApi { apiService.getMe().requireData() }
        tokenStorage.updateUser(user)
        return user
    }

    /**
     * 完成首次登录强制修改默认用户名、邮箱与密码，并落盘新双 Token。
     *
     * @param request 首次凭证修改请求参数
     * @return 新签发的双 Token 与更新后的用户资料
     */
    suspend fun completeInitialCredentials(request: InitialCredentialsRequest): AuthTokenVo {
        val vo = executeApi { apiService.updateInitialCredentials(request).requireData() }
        tokenStorage.saveSession(
            accessToken = vo.accessToken,
            refreshToken = vo.refreshToken,
            user = vo.user,
        )
        ZhiGeLog.i(TAG, "首次登录初始化凭证修改成功")
        return vo
    }

    /**
     * 更新个人昵称、简介与头像链接。
     *
     * @param nickname  新昵称
     * @param bio       新简介
     * @param avatarUrl 新头像地址
     * @return 更新后的用户资料
     */
    suspend fun updateProfile(
        nickname: String,
        bio: String?,
        avatarUrl: String?,
    ): UserProfileVo {
        val updated = executeApi {
            apiService.updateProfile(
                UpdateProfileRequest(
                    nickname = nickname.trim(),
                    bio = bio?.trim(),
                    avatarUrl = avatarUrl?.trim(),
                ),
            ).requireData()
        }
        tokenStorage.updateUser(updated)
        ZhiGeLog.i(TAG, "个人资料更新成功")
        return updated
    }

    /**
     * 修改账号密码；成功后主动清空本地凭证以提示用户使用新密码重新登录。
     *
     * @param oldPassword 当前密码
     * @param newPassword 新密码
     */
    suspend fun changePassword(oldPassword: String, newPassword: String) {
        executeApi {
            apiService.changePassword(
                ChangePasswordRequest(oldPassword = oldPassword, newPassword = newPassword),
            ).requireSuccess()
        }
        tokenStorage.clearSession()
        ZhiGeLog.i(TAG, "密码修改成功，已清空旧本地令牌")
    }

    /**
     * 退出登录：尝试通知后端吊销 RefreshToken，并无论网络是否可达均清空本地凭证。
     */
    suspend fun logout() {
        val refreshToken = tokenStorage.readSession()?.refreshToken
        runCatching {
            apiService.logout(LogoutRequest(refreshToken = refreshToken))
        }.onFailure {
            ZhiGeLog.w(TAG, "远端退出登录通知失败（将继续清理本地会话）：${it.message}")
        }
        tokenStorage.clearSession()
        ZhiGeLog.i(TAG, "已退出登录并清空本地会话")
    }

    companion object {
        private const val TAG = "知阁认证仓库"
    }
}

/**
 * 统一执行远端 Retrofit 请求并将 HTTP / 序列化 / 网络异常规范化为中文 [ApiException]。
 *
 * @param T     返回值类型
 * @param block 实际网络调用块
 * @return 正常业务结果
 * @throws ApiException 统一业务或网络异常
 */
suspend inline fun <T> executeApi(crossinline block: suspend () -> T): T {
    return try {
        block()
    } catch (ex: ApiException) {
        throw ex
    } catch (http: HttpException) {
        val body = runCatching { http.response()?.errorBody()?.string() }.getOrNull()
        val parsed = body?.let {
            runCatching {
                com.zhige.app.core.network.NetworkFactory.appJson
                    .decodeFromString<com.zhige.app.core.network.ResultEnvelope<Unit>>(it)
            }.getOrNull()
        }
        val code = parsed?.code ?: http.code()
        throw ApiException(code, ApiException.resolveFriendlyMessage(code, parsed?.message), http)
    } catch (ex: Exception) {
        throw ApiException(-1, "网络连接异常，请检查网络或稍后重试", ex)
    }
}
