package com.zhige.app.core.network

import com.zhige.app.core.security.StoredSession
import com.zhige.app.core.security.TokenRefreshCoordinator
import com.zhige.app.core.security.TokenStorage
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 反爬虫动态签名、合规 User-Agent 与 401 重试全新签名单元测试。
 */
class AntiCrawlSignerTest {

    /**
     * 验证规范路径处理（去除 query/fragment、UTF-8 中文解码、折叠前导斜杠）与 HMAC-SHA256 签名一致性。
     */
    @Test
    fun `签名路径规范化与HMAC摘要应与后端算法完全一致`() {
        val secret = "test-secret-2026"
        val fp = "v2|wd=0|lang=zh-CN|tz=Asia/Shanghai|scr=1080x2400"
        val signer = AntiCrawlSigner(
            secret = secret,
            fingerprint = fp,
            clock = { 1775000000000L },
            nonceSource = { "0123456789abcdef01234567" },
        )

        val headers = signer.sign("get", "//api/notes/by-slug/%E4%B8%AD%E6%96%87-doc?preview=1#toc")
        assertEquals("1775000000000", headers.timestamp)
        assertEquals("0123456789abcdef01234567", headers.nonce)
        assertEquals(fp, headers.fingerprint)

        val expectedPayload = "GET\n/api/notes/by-slug/中文-doc\n1775000000000\n0123456789abcdef01234567\n$fp"
        val expectedSign = AntiCrawlSigner.hmacSha256Hex(secret, expectedPayload)
        assertEquals(expectedSign, headers.signature)
        assertEquals(64, headers.signature.length)
    }

    /**
     * 验证生成的原生 User-Agent 满足长度要求且不包含会被后端拦截的客户端关键词。
     */
    @Test
    fun `构造的UserAgent必须合规且绝不包含okhttp或java关键词`() {
        val ua = AntiCrawlSigner.buildUserAgent("2.0.0", "15")
        assertTrue(ua.length >= 12)
        val lower = ua.lowercase()
        assertFalse(lower.contains("okhttp"))
        assertFalse(lower.contains("java/"))
        assertFalse(lower.contains("curl/"))
        assertFalse(lower.contains("axios/"))
    }

    /**
     * 验证 401 刷新 Token 后触发的重试请求会重新生成全新 Nonce 与有效签名，绝不重放旧 Nonce。
     */
    @Test
    fun `401刷新重试时网络层必须重新签发全新Nonce与签名`() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"code":40101,"message":"unauthorized"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code":0,"message":"ok","data":{}}"""))

            val seq = AtomicInteger(0)
            val signer = AntiCrawlSigner(
                secret = AntiCrawlSigner.DEFAULT_SIGN_SECRET,
                fingerprint = "v2|wd=0|lang=zh-CN|tz=Asia/Shanghai|scr=1080x2400",
                clock = { 1775000000000L + seq.get() * 1000L },
                nonceSource = { "nonce00000000000000000${seq.incrementAndGet()}" },
            )
            val storage = InMemoryTokenStorage(StoredSession("old-access", "old-refresh", null))
            val coordinator = TokenRefreshCoordinator(storage) {
                AuthTokenVo(
                    accessToken = "new-access",
                    refreshToken = "new-refresh",
                    expiresIn = 1800L,
                    user = UserProfileVo(id = "1", username = "admin"),
                )
            }
            val ua = AntiCrawlSigner.buildUserAgent("2.0.0", "14")
            val client = NetworkFactory.createApiOkHttpClient(
                signer = signer,
                userAgent = ua,
                tokenStorage = storage,
                refreshCoordinator = coordinator,
                enableHttpLogging = false,
            )

            val resp = client.newCall(
                Request.Builder().url(server.url("/api/notes/tree")).get().build(),
            ).execute()
            assertEquals(200, resp.code)
            resp.close()

            val firstReq = server.takeRequest()
            val retryReq = server.takeRequest()

            assertEquals("Bearer old-access", firstReq.getHeader("Authorization"))
            assertEquals("Bearer new-access", retryReq.getHeader("Authorization"))
            assertEquals(ua, firstReq.getHeader("User-Agent"))
            assertEquals(ua, retryReq.getHeader("User-Agent"))

            val firstNonce = firstReq.getHeader(AntiCrawlSigner.HEADER_NONCE)
            val retryNonce = retryReq.getHeader(AntiCrawlSigner.HEADER_NONCE)
            assertNotNull(firstNonce)
            assertNotNull(retryNonce)
            assertNotEquals("401 重试绝不能复用旧 Nonce", firstNonce, retryNonce)
            assertNotEquals(
                firstReq.getHeader(AntiCrawlSigner.HEADER_SIGN),
                retryReq.getHeader(AntiCrawlSigner.HEADER_SIGN),
            )
        } finally {
            server.shutdown()
        }
    }

    /**
     * 验证豁免签名的 `/api/health` 与 `/api/files/{id}/get/...` 不附加 HMAC 头但保留合规 UA。
     */
    @Test
    fun `健康检查与文件代理路径应豁免签名但保留合规UA`() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
            server.enqueue(MockResponse().setResponseCode(200).setBody("img"))

            val ua = AntiCrawlSigner.buildUserAgent("2.0.0", "14")
            val client = NetworkFactory.createRefreshOkHttpClient(
                signer = AntiCrawlSigner(AntiCrawlSigner.DEFAULT_SIGN_SECRET),
                userAgent = ua,
            )

            client.newCall(Request.Builder().url(server.url("/api/health")).get().build()).execute().close()
            client.newCall(Request.Builder().url(server.url("/api/files/1/get/a.png")).get().build()).execute().close()

            val healthReq = server.takeRequest()
            val fileReq = server.takeRequest()
            assertNull(healthReq.getHeader(AntiCrawlSigner.HEADER_SIGN))
            assertNull(fileReq.getHeader(AntiCrawlSigner.HEADER_SIGN))
            assertEquals(ua, healthReq.getHeader("User-Agent"))
            assertEquals(ua, fileReq.getHeader("User-Agent"))
        } finally {
            server.shutdown()
        }
    }
}

/**
 * 内存版 [TokenStorage] 实现，供纯 JVM 单元测试复用。
 */
internal class InMemoryTokenStorage(initial: StoredSession? = null) : TokenStorage {
    private val state = MutableStateFlow(initial)
    override val sessionFlow: Flow<StoredSession?> = state
    override suspend fun readSession(): StoredSession? = state.value
    override suspend fun saveSession(accessToken: String, refreshToken: String, user: UserProfileVo?) {
        state.value = StoredSession(accessToken, refreshToken, user ?: state.value?.user)
    }

    override suspend fun updateUser(user: UserProfileVo) {
        state.value = state.value?.copy(user = user)
    }

    override suspend fun clearSession() {
        state.value = null
    }
}
