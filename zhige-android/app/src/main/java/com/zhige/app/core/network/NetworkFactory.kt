package com.zhige.app.core.network

import android.os.Build
import com.zhige.app.BuildConfig
import com.zhige.app.core.log.ZhiGeLog
import com.zhige.app.core.security.TokenRefreshCoordinator
import com.zhige.app.core.security.TokenStorage
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * 知阁全站网络工厂：统一配置合规 User-Agent、动态 HMAC-SHA256 签名拦截器、Bearer 认证、
 * 401 单飞刷新重试器、Retrofit 实例、SSE 专用客户端与 Coil 图片加载客户端。
 */
object NetworkFactory {

    private const val TAG = "知阁网络工厂"

    /**
     * 全局宽容型 Kotlinx Serialization JSON 解析器，兼容服务端新增可选字段。
     */
    val appJson: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
        isLenient = true
    }

    /**
     * 获取当前编译期注入的规范化站点根地址（末尾确保带 `/` 供 Retrofit 使用）。
     *
     * @param rawBaseUrl 原始站点地址（默认取 `BuildConfig.ZHIGE_SITE_URL`）
     * @return 末尾带 `/` 的合法基础 URL
     */
    fun normalizeBaseUrl(rawBaseUrl: String = BuildConfig.ZHIGE_SITE_URL): String {
        val trimmed = rawBaseUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) {
            return "https://localhost/"
        }
        return "$trimmed/"
    }

    /**
     * 将站内相对路径（如 `/api/files/1/get/a.png`）补全为完整绝对 URL。
     *
     * @param pathOrUrl  相对路径或完整 URL
     * @param rawBaseUrl 站点根地址
     * @return 完整可访问 URL
     */
    fun resolveAssetUrl(
        pathOrUrl: String,
        rawBaseUrl: String = BuildConfig.ZHIGE_SITE_URL,
    ): String {
        val trimmed = pathOrUrl.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("data:", ignoreCase = true)
        ) {
            return trimmed
        }
        val base = rawBaseUrl.trim().trimEnd('/')
        if (base.isEmpty()) return trimmed
        return if (trimmed.startsWith("/")) "$base$trimmed" else "$base/$trimmed"
    }

    /**
     * 构建当前设备合规的 `User-Agent` 字符串（严禁包含 `okhttp` 或 `java/`）。
     *
     * @return 满足后端风控校验的 `User-Agent`
     */
    fun currentUserAgent(): String {
        val osVersion = try {
            Build.VERSION.RELEASE ?: "14"
        } catch (_: Throwable) {
            "14"
        }
        return AntiCrawlSigner.buildUserAgent(BuildConfig.VERSION_NAME, osVersion)
    }

    /**
     * 构建仅用于执行 `/api/auth/refresh` 的独立 OkHttpClient（不含 401 Authenticator，避免刷新死循环）。
     *
     * @param signer    反爬动态签名器
     * @param userAgent 合规 User-Agent
     * @return 刷新专用 [OkHttpClient]
     */
    fun createRefreshOkHttpClient(
        signer: AntiCrawlSigner,
        userAgent: String,
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .addInterceptor(AntiCrawlOkHttpInterceptor(signer, userAgent, defaultAccept = "application/json"))
            .build()
    }

    /**
     * 构建主业务 REST API 使用的 [OkHttpClient]，集成动态重签、Bearer 注入与 401 单飞刷新重试。
     *
     * @param signer             反爬动态签名器
     * @param userAgent          合规 User-Agent
     * @param tokenStorage       加密令牌存储
     * @param refreshCoordinator 401 单飞刷新协调器
     * @param enableHttpLogging  是否开启调试级 HTTP 日志（仅 Debug 变体建议开启）
     * @return 主业务 [OkHttpClient]
     */
    fun createApiOkHttpClient(
        signer: AntiCrawlSigner,
        userAgent: String,
        tokenStorage: TokenStorage,
        refreshCoordinator: TokenRefreshCoordinator,
        enableHttpLogging: Boolean = BuildConfig.DEBUG,
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            // 先注入 Authorization，再在最后一步计算最新 HMAC 签名（保证每次重试都重新签名）
            .addInterceptor(AuthHeaderInterceptor(tokenStorage))
            .addNetworkInterceptor(
                AntiCrawlOkHttpInterceptor(signer, userAgent, defaultAccept = "application/json"),
            )
            .authenticator(TokenRefreshAuthenticator(refreshCoordinator))

        if (enableHttpLogging) {
            val logger = HttpLoggingInterceptor { message ->
                ZhiGeLog.d(TAG, "HTTP 调试日志：$message")
            }.apply {
                level = HttpLoggingInterceptor.Level.BASIC
                redactHeader("Authorization")
                redactHeader(AntiCrawlSigner.HEADER_SIGN)
            }
            builder.addInterceptor(logger)
        }
        return builder.build()
    }

    /**
     * 构建 AI SSE 长连接流式对话专用 [OkHttpClient]（关闭读超时以支持长思考流式输出）。
     *
     * @param signer    反爬动态签名器
     * @param userAgent 合规 User-Agent
     * @return SSE 专用 [OkHttpClient]
     */
    fun createSseOkHttpClient(
        signer: AntiCrawlSigner,
        userAgent: String,
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addNetworkInterceptor(
                AntiCrawlOkHttpInterceptor(signer, userAgent, defaultAccept = "text/event-stream"),
            )
            .build()
    }

    /**
     * 构建 Coil 图片加载专用 [OkHttpClient]：注入合规 `User-Agent` 且不发送跨站 `Referer`，
     * 以无感通过后端 `/api/files/{configId}/get/...` 防盗链与反爬校验。
     *
     * @param userAgent 合规 User-Agent
     * @return 图片加载专用 [OkHttpClient]
     */
    fun createImageOkHttpClient(userAgent: String): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", userAgent)
                    .removeHeader("Referer")
                    .build()
                chain.proceed(req)
            }
            .build()
    }

    /**
     * 构建主业务 [ZhiGeApiService] Retrofit 实例。
     *
     * @param baseUrl 站点根地址
     * @param client  配置好的 [OkHttpClient]
     * @return Retrofit 动态代理接口实例
     */
    fun createApiService(baseUrl: String, client: OkHttpClient): ZhiGeApiService {
        return Retrofit.Builder()
            .baseUrl(normalizeBaseUrl(baseUrl))
            .client(client)
            .addConverterFactory(appJson.asConverterFactory("application/json; charset=UTF-8".toMediaType()))
            .build()
            .create(ZhiGeApiService::class.java)
    }
}

/**
 * 反爬虫动态签名与合规请求头拦截器。
 *
 * 作为 NetworkInterceptor 挂载时，无论是首次请求还是 OkHttp Authenticator 触发的 401 重试请求，
 * 都会在发往网络前的最后一刻重新生成全新的 `X-Zhige-Ts`、`X-Zhige-Nonce` 与 `X-Zhige-Sign`，
 * 彻底杜绝重试导致的 `40310 ANTI_CRAWL_REPLAY_DETECTED`。
 *
 * @property signer        反爬签名器
 * @property userAgent     合规 User-Agent
 * @property defaultAccept 默认 Accept 头
 */
class AntiCrawlOkHttpInterceptor(
    private val signer: AntiCrawlSigner,
    private val userAgent: String,
    private val defaultAccept: String = "application/json",
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val encodedPath = original.url.encodedPath
        val builder = original.newBuilder()
            .header("User-Agent", userAgent)

        if (original.header("Accept").isNullOrBlank()) {
            builder.header("Accept", defaultAccept)
        }

        // `/api/health` 与 `/api/files/{configId}/get/**` 后端豁免签名校验
        val requiresSignature = encodedPath.startsWith("/api/") &&
            encodedPath != "/api/health" &&
            !FILE_PROXY_REGEX.matches(encodedPath)

        if (requiresSignature) {
            val headers = signer.sign(original.method, encodedPath)
            builder
                .header(AntiCrawlSigner.HEADER_TS, headers.timestamp)
                .header(AntiCrawlSigner.HEADER_NONCE, headers.nonce)
                .header(AntiCrawlSigner.HEADER_FP, headers.fingerprint)
                .header(AntiCrawlSigner.HEADER_SIGN, headers.signature)
        }

        return chain.proceed(builder.build())
    }

    companion object {
        private val FILE_PROXY_REGEX = Regex("^/api/files/[^/]+/get/.*$")
    }
}

/**
 * Bearer AccessToken 注入拦截器，为需要登录的接口自动附加 `Authorization: Bearer <token>`。
 *
 * @property tokenStorage 加密令牌存储
 */
class AuthHeaderInterceptor(
    private val tokenStorage: TokenStorage,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val path = original.url.encodedPath
        // 登录与刷新接口本身无需附加旧 Bearer Token
        if (path == "/api/auth/login" || path == "/api/auth/refresh" || original.header("Authorization") != null) {
            return chain.proceed(original)
        }
        val token = runBlocking { tokenStorage.readSession()?.accessToken }
        if (token.isNullOrBlank()) {
            return chain.proceed(original)
        }
        val authed = original.newBuilder()
            .header("Authorization", "Bearer $token")
            .build()
        return chain.proceed(authed)
    }
}

/**
 * HTTP 401 自动单飞刷新认证器。
 *
 * 当服务端返回 401 时委托 [TokenRefreshCoordinator] 执行单飞刷新，并最多重试 1 次；
 * 重试请求经过网络层 [AntiCrawlOkHttpInterceptor] 时会自动重新签发全新时间戳与 Nonce。
 *
 * @property refreshCoordinator 单飞刷新协调器
 */
class TokenRefreshAuthenticator(
    private val refreshCoordinator: TokenRefreshCoordinator,
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        val path = response.request.url.encodedPath
        if (path == "/api/auth/login" || path == "/api/auth/refresh") {
            return null
        }
        if (responseCount(response) >= MAX_RETRY_COUNT) {
            ZhiGeLog.w(TAG, "接口 $path 在 401 刷新重试后仍未授权，停止重试")
            return null
        }

        val failedToken = response.request.header("Authorization")
            ?.removePrefix("Bearer ")
            ?.trim()

        val newAccessToken = runBlocking {
            refreshCoordinator.refreshAccessTokenIfNeeded(failedToken)
        } ?: return null

        return response.request.newBuilder()
            .header("Authorization", "Bearer $newAccessToken")
            // 清除旧签名头，由网络层 AntiCrawlOkHttpInterceptor 强制重签全新 Nonce
            .removeHeader(AntiCrawlSigner.HEADER_TS)
            .removeHeader(AntiCrawlSigner.HEADER_NONCE)
            .removeHeader(AntiCrawlSigner.HEADER_SIGN)
            .build()
    }

    /**
     * 统计当前响应链已发生的连续认证重试次数，防止死循环。
     *
     * @param response 当前 HTTP 响应
     * @return 响应链深度
     */
    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }

    companion object {
        private const val TAG = "知阁401重试"
        private const val MAX_RETRY_COUNT = 2
    }
}
