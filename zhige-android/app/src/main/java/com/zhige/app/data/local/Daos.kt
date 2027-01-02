package com.zhige.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/**
 * 通用快照缓存数据访问对象。
 */
@Dao
interface SnapshotCacheDao {

    /**
     * 按键名查询单条缓存快照。
     *
     * @param key 缓存键名
     * @return 缓存实体或 `null`
     */
    @Query("SELECT * FROM snapshot_cache WHERE cacheKey = :key LIMIT 1")
    suspend fun get(key: String): SnapshotCacheEntity?

    /**
     * 写入或覆盖单条缓存快照。
     *
     * @param entity 快照实体
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SnapshotCacheEntity)

    /**
     * 清空全部快照缓存。
     */
    @Query("DELETE FROM snapshot_cache")
    suspend fun clearAll()
}

/**
 * 文章离线缓存数据访问对象，提供秒开读取与离线降级全文检索。
 */
@Dao
interface NoteCacheDao {

    /**
     * 按 Slug 获取离线缓存文章。
     *
     * @param slug 文章短路径
     * @return 缓存文章实体或 `null`
     */
    @Query("SELECT * FROM note_cache WHERE slug = :slug LIMIT 1")
    suspend fun getBySlug(slug: String): NoteCacheEntity?

    /**
     * 写入或覆盖单篇文章缓存。
     *
     * @param entity 文章缓存实体
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: NoteCacheEntity)

    /**
     * 在已缓存文章中进行本地关键字模糊检索（标题/摘要/正文/分类/标签），供断网降级使用。
     *
     * @param pattern SQL `LIKE` 模糊匹配串（如 `%kotlin%`）
     * @param limit   最大返回条数
     * @return 匹配的离线文章列表
     */
    @Query(
        """
        SELECT * FROM note_cache
        WHERE title LIKE :pattern
           OR excerpt LIKE :pattern
           OR content LIKE :pattern
           OR category LIKE :pattern
           OR tagsText LIKE :pattern
        ORDER BY cachedAtMs DESC
        LIMIT :limit
        """,
    )
    suspend fun searchOffline(pattern: String, limit: Int = 30): List<NoteCacheEntity>

    /**
     * 统计当前本地已缓存的文章总数。
     *
     * @return 已缓存文章篇数
     */
    @Query("SELECT COUNT(*) FROM note_cache")
    suspend fun countAll(): Int

    /**
     * 清空全部文章离线缓存。
     */
    @Query("DELETE FROM note_cache")
    suspend fun clearAll()
}

/**
 * 本地阅读进度与待同步队列数据访问对象。
 */
@Dao
interface LocalReadProgressDao {

    /**
     * 按文档 ID 查询本地记录的阅读进度。
     *
     * @param docId 文档雪花 ID
     * @return 进度实体或 `null`
     */
    @Query("SELECT * FROM local_read_progress WHERE docId = :docId LIMIT 1")
    suspend fun getByDocId(docId: String): LocalReadProgressEntity?

    /**
     * 按文档 Slug 查询本地记录的阅读进度。
     *
     * @param slug 文档短路径
     * @return 进度实体或 `null`
     */
    @Query("SELECT * FROM local_read_progress WHERE slug = :slug LIMIT 1")
    suspend fun getBySlug(slug: String): LocalReadProgressEntity?

    /**
     * 查询所有尚未成功同步至服务端的本地阅读进度记录。
     *
     * @return 待同步列表
     */
    @Query("SELECT * FROM local_read_progress WHERE pendingSync = 1 ORDER BY updatedAtMs ASC")
    suspend fun getPendingSync(): List<LocalReadProgressEntity>

    /**
     * 写入或更新本地阅读进度。
     *
     * @param entity 进度实体
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: LocalReadProgressEntity)

    /**
     * 将指定文档标记为已与服务端同步。
     *
     * @param docId 文档雪花 ID
     */
    @Query("UPDATE local_read_progress SET pendingSync = 0 WHERE docId = :docId")
    suspend fun markSynced(docId: String)

    /**
     * 清空本地阅读进度记录。
     */
    @Query("DELETE FROM local_read_progress")
    suspend fun clearAll()
}

/**
 * AI 会话与历史消息离线缓存数据访问对象。
 */
@Dao
interface AiCacheDao {

    /**
     * 读取全部离线缓存的 AI 会话列表。
     *
     * @return 按缓存时间倒序的会话列表
     */
    @Query("SELECT * FROM ai_session_cache ORDER BY cachedAtMs DESC")
    suspend fun getSessions(): List<AiSessionCacheEntity>

    /**
     * 批量覆盖保存 AI 会话列表。
     *
     * @param sessions 会话缓存实体列表
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSessions(sessions: List<AiSessionCacheEntity>)

    /**
     * 删除指定 AI 会话及其消息缓存。
     *
     * @param sessionId 会话 ID
     */
    @Query("DELETE FROM ai_session_cache WHERE sessionId = :sessionId")
    suspend fun deleteSession(sessionId: String)

    /**
     * 读取指定会话的离线缓存消息列表 JSON。
     *
     * @param sessionId 会话 ID
     * @return 消息缓存实体或 `null`
     */
    @Query("SELECT * FROM ai_messages_cache WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getMessages(sessionId: String): AiMessagesCacheEntity?

    /**
     * 保存指定会话的消息缓存快照。
     *
     * @param entity 消息缓存实体
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(entity: AiMessagesCacheEntity)

    /**
     * 删除指定会话的消息缓存。
     *
     * @param sessionId 会话 ID
     */
    @Query("DELETE FROM ai_messages_cache WHERE sessionId = :sessionId")
    suspend fun deleteMessages(sessionId: String)

    /**
     * 清空全部 AI 会话缓存。
     */
    @Query("DELETE FROM ai_session_cache")
    suspend fun clearAllSessions()

    /**
     * 清空全部 AI 消息缓存。
     */
    @Query("DELETE FROM ai_messages_cache")
    suspend fun clearAllMessages()
}
