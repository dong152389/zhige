package com.zhige.app.core.security

import com.zhige.app.core.network.AuthTokenVo
import com.zhige.app.core.network.InMemoryTokenStorage
import com.zhige.app.core.network.UserProfileVo
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 401 双 Token 单飞刷新协调器单元测试。
 */
class TokenRefreshCoordinatorTest {

    /**
     * 验证 8 个并发协程同时触发 401 时，远端刷新接口仅被调用 1 次且所有请求复用同一新令牌。
     */
    @Test
    fun `并发401刷新必须严格单飞仅执行一次远端轮换`() = runTest {
        val storage = InMemoryTokenStorage(StoredSession("expired-token", "refresh-1", null))
        val refreshCalls = AtomicInteger(0)

        val coordinator = TokenRefreshCoordinator(storage) { oldRefresh ->
            assertEquals("refresh-1", oldRefresh)
            refreshCalls.incrementAndGet()
            delay(50)
            AuthTokenVo(
                accessToken = "rotated-access-2",
                refreshToken = "rotated-refresh-2",
                expiresIn = 1800L,
                user = UserProfileVo(id = "1", username = "admin"),
            )
        }

        val results = (1..8).map {
            async { coordinator.refreshAccessTokenIfNeeded("expired-token") }
        }.awaitAll()

        assertEquals(1, refreshCalls.get())
        assertTrueAllEquals("rotated-access-2", results)
        assertEquals("rotated-refresh-2", storage.readSession()?.refreshToken)
    }

    /**
     * 验证刷新令牌失效时清空本地会话并广播会话过期中文提示事件。
     */
    @Test
    fun `刷新令牌失效时应清空凭证并广播会话过期提示`() = runTest {
        val storage = InMemoryTokenStorage(StoredSession("expired-token", "revoked-refresh", null))
        val coordinator = TokenRefreshCoordinator(storage) {
            throw IllegalStateException("RefreshToken 已失效")
        }

        var receivedMsg: String? = null
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            receivedMsg = coordinator.sessionExpiredEvents.first()
        }

        val token = coordinator.refreshAccessTokenIfNeeded("expired-token")
        assertNull(token)
        assertNull(storage.readSession())
        collector.join()
        assertEquals("登录状态已过期，请重新登录", receivedMsg)
    }

    private fun assertTrueAllEquals(expected: String, items: List<String?>) {
        for (item in items) {
            assertEquals(expected, item)
        }
    }
}
