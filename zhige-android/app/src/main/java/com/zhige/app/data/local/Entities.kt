package com.zhige.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 通用单行 JSON 快照缓存表（用于首页聚合、目录树、阅读进度汇总与 AI 元数据）。
 *
 * @property cacheKey    缓存逻辑主键（如 `home`、`tree`、`progress_summary`、`ai_meta`）
 * @property payloadJson 序列化后的 JSON 文本
 * @property updatedAtMs 最近写入毫秒时间戳
 */
@Entity(tableName = "snapshot_cache")
data class SnapshotCacheEntity(
    @PrimaryKey
    val cacheKey: String,
    val payloadJson: String,
    val updatedAtMs: Long,
)

/**
 * 已浏览文章的离线缓存表，支持秒开阅读与断网时的本地离线关键词搜索降级。
 *
 * @property slug        文章唯一短路径主键
 * @property docId       文章雪花 ID
 * @property title       文章标题（用于离线检索匹配）
 * @property excerpt     文章摘要（用于离线检索匹配与摘要回显）
 * @property category    文章分类
 * @property tagsText    逗号拼接的标签文本
 * @property visibility  可见性（`PUBLIC` / `PRIVATE`）
 * @property content     完整 Markdown 原文
 * @property detailJson  完整 [com.zhige.app.core.network.NoteDetailVo] 序列化 JSON
 * @property updatedAt   文章服务端更新时间
 * @property cachedAtMs  本地缓存毫秒时间戳
 */
@Entity(
    tableName = "note_cache",
    indices = [Index(value = ["docId"])],
)
data class NoteCacheEntity(
    @PrimaryKey
    val slug: String,
    val docId: String,
    val title: String,
    val excerpt: String,
    val category: String,
    val tagsText: String,
    val visibility: String,
    val content: String,
    val detailJson: String,
    val updatedAt: String?,
    val cachedAtMs: Long,
)

/**
 * 本地阅读进度表（同时承担离线进度恢复与联网后自动补发同步队列）。
 *
 * @property docId           文档雪花 ID 主键
 * @property slug            文档短路径
 * @property progressPercent 本地记录的最高阅读百分比（0..100）
 * @property lastHeadingId   最近停留的标题锚点 ID
 * @property pendingSync     是否尚有未成功上报服务端的增量变更
 * @property updatedAtMs     最近本地更新毫秒时间戳
 */
@Entity(
    tableName = "local_read_progress",
    indices = [Index(value = ["slug"])],
)
data class LocalReadProgressEntity(
    @PrimaryKey
    val docId: String,
    val slug: String,
    val progressPercent: Int,
    val lastHeadingId: String,
    val pendingSync: Boolean,
    val updatedAtMs: Long,
)

/**
 * AI 会话离线缓存表，支持断网时回看历史会话列表。
 *
 * @property sessionId     会话雪花 ID 主键
 * @property title         会话标题
 * @property scopeType     对话范围（`ALL` / `DOC`）
 * @property docId         关联文档 ID（可选）
 * @property sessionJson   完整 [com.zhige.app.core.network.AiSessionVo] 序列化 JSON
 * @property lastMessageAt 最近消息时间字符串
 * @property cachedAtMs    本地缓存毫秒时间戳
 */
@Entity(tableName = "ai_session_cache")
data class AiSessionCacheEntity(
    @PrimaryKey
    val sessionId: String,
    val title: String,
    val scopeType: String,
    val docId: String?,
    val sessionJson: String,
    val lastMessageAt: String?,
    val cachedAtMs: Long,
)

/**
 * AI 会话消息离线缓存表，支持断网时只读回看历史对话与引用来源。
 *
 * @property sessionId    会话 ID 主键
 * @property messagesJson 序列化后的 `List<AiMessageVo>` JSON
 * @property cachedAtMs   本地缓存毫秒时间戳
 */
@Entity(tableName = "ai_messages_cache")
data class AiMessagesCacheEntity(
    @PrimaryKey
    val sessionId: String,
    val messagesJson: String,
    val cachedAtMs: Long,
)
