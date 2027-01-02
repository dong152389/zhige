package com.zhige.app.data.repository

import com.zhige.app.core.network.AiChatStreamRequest
import com.zhige.app.core.network.AiMessageVo
import com.zhige.app.core.network.AiPortalMetaVo
import com.zhige.app.core.network.AiSessionVo
import com.zhige.app.core.network.AiSseClient
import com.zhige.app.core.network.AiSseEvent
import com.zhige.app.core.network.CreateAiSessionRequest
import com.zhige.app.core.network.NetworkFactory
import com.zhige.app.core.network.UpdateAiSessionRequest
import com.zhige.app.core.network.ZhiGeApiService
import com.zhige.app.core.network.requireData
import com.zhige.app.core.network.requireSuccess
import com.zhige.app.data.local.AiCacheDao
import com.zhige.app.data.local.AiMessagesCacheEntity
import com.zhige.app.data.local.AiSessionCacheEntity
import com.zhige.app.data.local.SnapshotCacheDao
import com.zhige.app.data.local.SnapshotCacheEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * AI 知识库问答仓库：负责元数据、会话 CRUD、离线历史回看缓存以及 SSE 流式问答调度。
 *
 * @property apiService       门户 REST API
 * @property sseClient        AI 流式对话 SSE 客户端
 * @property aiCacheDao       AI 会话与消息离线缓存 DAO
 * @property snapshotCacheDao 快照缓存 DAO（缓存 AI 元数据）
 * @property json             JSON 序列化器
 */
class AiRepository(
    private val apiService: ZhiGeApiService,
    private val sseClient: AiSseClient,
    private val aiCacheDao: AiCacheDao,
    private val snapshotCacheDao: SnapshotCacheDao,
    private val json: Json = NetworkFactory.appJson,
) {

    /**
     * 读取本地缓存的 AI 门户元数据。
     *
     * @return 缓存的 [AiPortalMetaVo] 或 `null`
     */
    suspend fun readCachedMeta(): AiPortalMetaVo? {
        val raw = snapshotCacheDao.get(KEY_AI_META)?.payloadJson ?: return null
        return runCatching { json.decodeFromString<AiPortalMetaVo>(raw) }.getOrNull()
    }

    /**
     * 拉取最新 AI 门户元数据并写入本地缓存。
     *
     * @return 最新 AI 门户元数据
     */
    suspend fun refreshMeta(): AiPortalMetaVo {
        val meta = executeApi { apiService.getAiMeta().requireData() }
        snapshotCacheDao.upsert(
            SnapshotCacheEntity(
                cacheKey = KEY_AI_META,
                payloadJson = json.encodeToString(meta),
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
        return meta
    }

    /**
     * 读取离线缓存的 AI 会话列表。
     *
     * @return 缓存会话列表
     */
    suspend fun readCachedSessions(): List<AiSessionVo> {
        return aiCacheDao.getSessions().mapNotNull { row ->
            runCatching { json.decodeFromString<AiSessionVo>(row.sessionJson) }.getOrNull()
        }
    }

    /**
     * 刷新 AI 历史会话列表并同步覆盖本地离线缓存。
     *
     * @return 最新会话列表
     */
    suspend fun refreshSessions(): List<AiSessionVo> {
        val sessions = executeApi { apiService.getAiSessions().requireData() }
        val now = System.currentTimeMillis()
        aiCacheDao.clearAllSessions()
        if (sessions.isNotEmpty()) {
            aiCacheDao.upsertSessions(
                sessions.mapIndexed { idx, s ->
                    AiSessionCacheEntity(
                        sessionId = s.id,
                        title = s.title,
                        scopeType = s.scopeType,
                        docId = s.docId,
                        sessionJson = json.encodeToString(s),
                        lastMessageAt = s.lastMessageAt,
                        cachedAtMs = now - idx,
                    )
                },
            )
        }
        return sessions
    }

    /**
     * 新建 AI 问答会话并写入本地缓存。
     *
     * @param request 创建会话参数
     * @return 新建成功的会话对象
     */
    suspend fun createSession(request: CreateAiSessionRequest): AiSessionVo {
        val created = executeApi { apiService.createAiSession(request).requireData() }
        aiCacheDao.upsertSessions(
            listOf(
                AiSessionCacheEntity(
                    sessionId = created.id,
                    title = created.title,
                    scopeType = created.scopeType,
                    docId = created.docId,
                    sessionJson = json.encodeToString(created),
                    lastMessageAt = created.lastMessageAt,
                    cachedAtMs = System.currentTimeMillis(),
                ),
            ),
        )
        return created
    }

    /**
     * 更新指定会话的标题、模型偏好或严格知识库开关。
     *
     * @param sessionId 会话 ID
     * @param request   更新请求体
     * @return 更新后的会话对象
     */
    suspend fun updateSession(sessionId: String, request: UpdateAiSessionRequest): AiSessionVo {
        val updated = executeApi { apiService.updateAiSession(sessionId, request).requireData() }
        aiCacheDao.upsertSessions(
            listOf(
                AiSessionCacheEntity(
                    sessionId = updated.id,
                    title = updated.title,
                    scopeType = updated.scopeType,
                    docId = updated.docId,
                    sessionJson = json.encodeToString(updated),
                    lastMessageAt = updated.lastMessageAt,
                    cachedAtMs = System.currentTimeMillis(),
                ),
            ),
        )
        return updated
    }

    /**
     * 删除指定 AI 会话并同步清除其本地离线消息缓存。
     *
     * @param sessionId 会话 ID
     */
    suspend fun deleteSession(sessionId: String) {
        executeApi { apiService.deleteAiSession(sessionId).requireSuccess() }
        aiCacheDao.deleteSession(sessionId)
        aiCacheDao.deleteMessages(sessionId)
    }

    /**
     * 读取离线缓存的指定会话历史消息列表。
     *
     * @param sessionId 会话 ID
     * @return 缓存消息列表，无缓存时返回 `null`
     */
    suspend fun readCachedMessages(sessionId: String): List<AiMessageVo>? {
        val raw = aiCacheDao.getMessages(sessionId)?.messagesJson ?: return null
        return runCatching { json.decodeFromString<List<AiMessageVo>>(raw) }.getOrNull()
    }

    /**
     * 拉取指定会话的最新完整消息列表并更新离线缓存。
     *
     * @param sessionId 会话 ID
     * @return 最新消息列表
     */
    suspend fun refreshMessages(sessionId: String): List<AiMessageVo> {
        val messages = executeApi { apiService.getAiMessages(sessionId).requireData() }
        cacheMessages(sessionId, messages)
        return messages
    }

    /**
     * 将会话消息列表落盘至离线缓存（供流式生成完成后立即刷新本地历史）。
     *
     * @param sessionId 会话 ID
     * @param messages  最新消息列表
     */
    suspend fun cacheMessages(sessionId: String, messages: List<AiMessageVo>) {
        aiCacheDao.upsertMessages(
            AiMessagesCacheEntity(
                sessionId = sessionId,
                messagesJson = json.encodeToString(messages),
                cachedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    /**
     * 发起流式问答并返回 SSE 事件冷流。
     *
     * @param request 流式问答请求参数
     * @return SSE 事件流
     */
    fun streamChat(request: AiChatStreamRequest): Flow<AiSseEvent> = sseClient.streamChat(request)

    companion object {
        private const val KEY_AI_META = "ai_portal_meta"
    }
}
