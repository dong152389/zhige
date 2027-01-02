package com.zhige.app.data.repository

import com.zhige.app.core.network.AiChatStreamRequest
import com.zhige.app.core.network.AiMessageVo
import com.zhige.app.core.network.AiPortalMetaVo
import com.zhige.app.core.network.AiSessionVo
import com.zhige.app.core.network.AuthTokenVo
import com.zhige.app.core.network.ChangePasswordRequest
import com.zhige.app.core.network.CreateAiSessionRequest
import com.zhige.app.core.network.HomeVo
import com.zhige.app.core.network.InitialCredentialsRequest
import com.zhige.app.core.network.LoginRequest
import com.zhige.app.core.network.LogoutRequest
import com.zhige.app.core.network.NoteDetailVo
import com.zhige.app.core.network.NoteTreeNodeVo
import com.zhige.app.core.network.PageVo
import com.zhige.app.core.network.ReadProgressItemVo
import com.zhige.app.core.network.ReadProgressSummaryVo
import com.zhige.app.core.network.RecentDocVo
import com.zhige.app.core.network.RefreshRequest
import com.zhige.app.core.network.ResultEnvelope
import com.zhige.app.core.network.SearchResultVo
import com.zhige.app.core.network.ShowcaseDocVo
import com.zhige.app.core.network.SiteInfoVo
import com.zhige.app.core.network.UpdateAiSessionRequest
import com.zhige.app.core.network.UpdateProfileRequest
import com.zhige.app.core.network.UpsertReadProgressRequest
import com.zhige.app.core.network.UserProfileVo
import com.zhige.app.core.network.ZhiGeApiService
import com.zhige.app.data.local.AiCacheDao
import com.zhige.app.data.local.AiMessagesCacheEntity
import com.zhige.app.data.local.AiSessionCacheEntity
import com.zhige.app.data.local.LocalReadProgressDao
import com.zhige.app.data.local.LocalReadProgressEntity
import com.zhige.app.data.local.NoteCacheDao
import com.zhige.app.data.local.NoteCacheEntity
import com.zhige.app.data.local.SnapshotCacheDao
import com.zhige.app.data.local.SnapshotCacheEntity
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 门户仓库离线降级搜索与离线阅读进度队列补发单元测试。
 */
class OfflineCacheAndSearchTest {

    /**
     * 验证在线搜索网络中断时自动降级查询本地缓存文章并截取匹配片段。
     */
    @Test
    fun `断网搜索应自动降级至本地缓存并标记离线状态`() = runTest {
        val fakeApi = FakePortalApi(failNetwork = true)
        val noteDao = FakeNoteCacheDao().apply {
            upsert(
                NoteCacheEntity(
                    slug = "compose-guide",
                    docId = "101",
                    title = "Jetpack Compose 实战笔记",
                    excerpt = "Compose 渲染优化要点",
                    category = "Android",
                    tagsText = "Compose,Kotlin",
                    visibility = "PUBLIC",
                    content = "在 Android 原生开发中，使用 Jetpack Compose 与 Room 离线缓存可以实现秒开体验。",
                    detailJson = "{}",
                    updatedAt = "2026-12-30T10:00:00",
                    cachedAtMs = 1000L,
                ),
            )
        }
        val repo = PortalRepository(
            apiService = fakeApi,
            snapshotCacheDao = FakeSnapshotDao(),
            noteCacheDao = noteDao,
            localProgressDao = FakeProgressDao(),
            aiCacheDao = FakeAiCacheDao(),
            appContext = null,
        )

        val outcome = repo.searchWithOfflineFallback("Room")
        assertTrue(outcome.isOffline)
        assertEquals(1, outcome.result.hits.size)
        assertEquals("compose-guide", outcome.result.hits.first().slug)
        assertTrue(outcome.result.hits.first().snippet.contains("Room"))
    }

    /**
     * 验证断网阅读时本地暂存进度（pendingSync=true），恢复联网后调用 flush 自动补发并清除待同步标记。
     */
    @Test
    fun `离线阅读进度应先落盘并在恢复联网后自动补发同步`() = runTest {
        val fakeApi = FakePortalApi(failNetwork = true)
        val progressDao = FakeProgressDao()
        val repo = PortalRepository(
            apiService = fakeApi,
            snapshotCacheDao = FakeSnapshotDao(),
            noteCacheDao = FakeNoteCacheDao(),
            localProgressDao = progressDao,
            aiCacheDao = FakeAiCacheDao(),
            appContext = null,
        )

        // 1. 断网状态下记录阅读进度
        repo.recordReadProgress(docId = "888", slug = "kotlin-flow", progressPercent = 65, lastHeadingId = "冷流与热流")
        val savedOffline = progressDao.getByDocId("888")!!
        assertEquals(65, savedOffline.progressPercent)
        assertEquals("冷流与热流", savedOffline.lastHeadingId)
        assertTrue(savedOffline.pendingSync)

        // 2. 恢复联网后触发补发
        fakeApi.failNetwork = false
        repo.flushPendingProgress()

        val synced = progressDao.getByDocId("888")!!
        assertFalse(synced.pendingSync)
        assertEquals(1, fakeApi.syncedProgressCount)
    }
}

private class FakePortalApi(var failNetwork: Boolean = false) : ZhiGeApiService {
    var syncedProgressCount: Int = 0

    override suspend fun search(query: String, page: Int, size: Int): ResultEnvelope<SearchResultVo> {
        if (failNetwork) throw IOException("模拟离线断网")
        return ResultEnvelope(0, "ok", SearchResultVo(query = query))
    }

    override suspend fun upsertReadProgress(
        docId: String,
        request: UpsertReadProgressRequest,
    ): ResultEnvelope<ReadProgressItemVo> {
        if (failNetwork) throw IOException("模拟离线断网")
        syncedProgressCount++
        return ResultEnvelope(
            0,
            "ok",
            ReadProgressItemVo(
                docId = docId,
                progressPercent = request.progressPercent,
                lastHeadingId = request.lastHeadingId.orEmpty(),
            ),
        )
    }

    override suspend fun getSiteInfo(): ResultEnvelope<SiteInfoVo> = ResultEnvelope(0, "ok", SiteInfoVo())
    override suspend fun login(request: LoginRequest): ResultEnvelope<AuthTokenVo> = error("unused")
    override suspend fun refresh(request: RefreshRequest): ResultEnvelope<AuthTokenVo> = error("unused")
    override suspend fun logout(request: LogoutRequest): ResultEnvelope<Unit> = ResultEnvelope(0, "ok", Unit)
    override suspend fun getMe(): ResultEnvelope<UserProfileVo> = ResultEnvelope(0, "ok", UserProfileVo())
    override suspend fun updateInitialCredentials(request: InitialCredentialsRequest): ResultEnvelope<AuthTokenVo> = error("unused")
    override suspend fun updateProfile(request: UpdateProfileRequest): ResultEnvelope<UserProfileVo> = error("unused")
    override suspend fun changePassword(request: ChangePasswordRequest): ResultEnvelope<Unit> = ResultEnvelope(0, "ok", Unit)
    override suspend fun getHome(): ResultEnvelope<HomeVo> = ResultEnvelope(0, "ok", HomeVo())
    override suspend fun getSectionDocs(sectionId: String, subGroupId: String?, limit: Int): ResultEnvelope<List<ShowcaseDocVo>> = ResultEnvelope(0, "ok", emptyList())
    override suspend fun getHomeArticles(category: String?, tag: String?, page: Int, size: Int): ResultEnvelope<PageVo<RecentDocVo>> = ResultEnvelope(0, "ok", PageVo())
    override suspend fun getNoteTree(): ResultEnvelope<List<NoteTreeNodeVo>> = ResultEnvelope(0, "ok", emptyList())
    override suspend fun getNoteBySlug(slug: String): ResultEnvelope<NoteDetailVo> = error("unused")
    override suspend fun getReadProgressSummary(): ResultEnvelope<ReadProgressSummaryVo> = ResultEnvelope(0, "ok", ReadProgressSummaryVo())
    override suspend fun getAiMeta(): ResultEnvelope<AiPortalMetaVo> = ResultEnvelope(0, "ok", AiPortalMetaVo())
    override suspend fun getAiSessions(): ResultEnvelope<List<AiSessionVo>> = ResultEnvelope(0, "ok", emptyList())
    override suspend fun createAiSession(request: CreateAiSessionRequest): ResultEnvelope<AiSessionVo> = error("unused")
    override suspend fun updateAiSession(sessionId: String, request: UpdateAiSessionRequest): ResultEnvelope<AiSessionVo> = error("unused")
    override suspend fun deleteAiSession(sessionId: String): ResultEnvelope<Unit> = ResultEnvelope(0, "ok", Unit)
    override suspend fun getAiMessages(sessionId: String): ResultEnvelope<List<AiMessageVo>> = ResultEnvelope(0, "ok", emptyList())
}

private class FakeSnapshotDao : SnapshotCacheDao {
    private val map = mutableMapOf<String, SnapshotCacheEntity>()
    override suspend fun get(key: String): SnapshotCacheEntity? = map[key]
    override suspend fun upsert(entity: SnapshotCacheEntity) { map[entity.cacheKey] = entity }
    override suspend fun clearAll() { map.clear() }
}

private class FakeNoteCacheDao : NoteCacheDao {
    private val map = mutableMapOf<String, NoteCacheEntity>()
    override suspend fun getBySlug(slug: String): NoteCacheEntity? = map[slug]
    override suspend fun upsert(entity: NoteCacheEntity) { map[entity.slug] = entity }
    override suspend fun searchOffline(pattern: String, limit: Int): List<NoteCacheEntity> {
        val needle = pattern.trim('%')
        return map.values.filter {
            it.title.contains(needle, ignoreCase = true) ||
                it.excerpt.contains(needle, ignoreCase = true) ||
                it.content.contains(needle, ignoreCase = true) ||
                it.category.contains(needle, ignoreCase = true) ||
                it.tagsText.contains(needle, ignoreCase = true)
        }.take(limit)
    }

    override suspend fun countAll(): Int = map.size
    override suspend fun clearAll() { map.clear() }
}

private class FakeProgressDao : LocalReadProgressDao {
    private val map = mutableMapOf<String, LocalReadProgressEntity>()
    override suspend fun getByDocId(docId: String): LocalReadProgressEntity? = map[docId]
    override suspend fun getBySlug(slug: String): LocalReadProgressEntity? = map.values.firstOrNull { it.slug == slug }
    override suspend fun getPendingSync(): List<LocalReadProgressEntity> = map.values.filter { it.pendingSync }
    override suspend fun upsert(entity: LocalReadProgressEntity) { map[entity.docId] = entity }
    override suspend fun markSynced(docId: String) { map[docId]?.let { map[docId] = it.copy(pendingSync = false) } }
    override suspend fun clearAll() { map.clear() }
}

private class FakeAiCacheDao : AiCacheDao {
    override suspend fun getSessions(): List<AiSessionCacheEntity> = emptyList()
    override suspend fun upsertSessions(sessions: List<AiSessionCacheEntity>) {}
    override suspend fun deleteSession(sessionId: String) {}
    override suspend fun getMessages(sessionId: String): AiMessagesCacheEntity? = null
    override suspend fun upsertMessages(entity: AiMessagesCacheEntity) {}
    override suspend fun deleteMessages(sessionId: String) {}
    override suspend fun clearAllSessions() {}
    override suspend fun clearAllMessages() {}
}
