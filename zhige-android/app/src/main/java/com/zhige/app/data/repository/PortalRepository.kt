package com.zhige.app.data.repository

import android.content.Context
import com.zhige.app.core.log.ZhiGeLog
import com.zhige.app.core.network.HomeVo
import com.zhige.app.core.network.NetworkFactory
import com.zhige.app.core.network.NoteDetailVo
import com.zhige.app.core.network.NoteTreeNodeVo
import com.zhige.app.core.network.PageVo
import com.zhige.app.core.network.ReadProgressSummaryVo
import com.zhige.app.core.network.RecentDocVo
import com.zhige.app.core.network.SearchHitVo
import com.zhige.app.core.network.SearchResultVo
import com.zhige.app.core.network.ShowcaseDocVo
import com.zhige.app.core.network.UpsertReadProgressRequest
import com.zhige.app.core.network.ZhiGeApiService
import com.zhige.app.core.network.requireData
import com.zhige.app.data.local.AiCacheDao
import com.zhige.app.data.local.LocalReadProgressDao
import com.zhige.app.data.local.LocalReadProgressEntity
import com.zhige.app.data.local.NoteCacheDao
import com.zhige.app.data.local.NoteCacheEntity
import com.zhige.app.data.local.SnapshotCacheDao
import com.zhige.app.data.local.SnapshotCacheEntity
import com.zhige.app.data.local.ZhiGeDatabase
import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 带离线来源标识的搜索结果模型。
 *
 * @property result    搜索结果数据
 * @property isOffline 是否为断网降级后的本地 Room 缓存搜索结果
 */
data class SearchOutcome(
    val result: SearchResultVo,
    val isOffline: Boolean,
)

/**
 * 本地缓存统计信息。
 *
 * @property cachedNoteCount 已离线缓存文章篇数
 * @property totalBytes      数据库与图片磁盘缓存总占用字节数
 */
data class CacheStats(
    val cachedNoteCount: Int,
    val totalBytes: Long,
)

/**
 * 门户阅读数据仓库：采用 Stale-While-Revalidate（先读本地缓存秒开，再后台静默刷新）策略，
 * 同时管理离线阅读进度本地持久化与联网补发、断网降级本地检索及缓存统计清理。
 *
 * @property apiService          门户 REST API
 * @property snapshotCacheDao    快照缓存 DAO
 * @property noteCacheDao        文章离线缓存 DAO
 * @property localProgressDao    本地阅读进度与待同步队列 DAO
 * @property aiCacheDao          AI 缓存 DAO（用于统一清理缓存）
 * @property appContext          应用上下文（用于统计与清理磁盘缓存目录）
 * @property json                JSON 序列化器
 */
class PortalRepository(
    private val apiService: ZhiGeApiService,
    private val snapshotCacheDao: SnapshotCacheDao,
    private val noteCacheDao: NoteCacheDao,
    private val localProgressDao: LocalReadProgressDao,
    private val aiCacheDao: AiCacheDao,
    private val appContext: Context?,
    private val json: Json = NetworkFactory.appJson,
) {

    /**
     * 读取本地缓存的首页聚合数据（用于冷启动秒开）。
     *
     * @return 缓存的 [HomeVo]，无缓存时返回 `null`
     */
    suspend fun readCachedHome(): HomeVo? {
        val raw = snapshotCacheDao.get(KEY_HOME)?.payloadJson ?: return null
        return runCatching { json.decodeFromString<HomeVo>(raw) }.getOrNull()
    }

    /**
     * 拉取最新首页聚合数据并写入本地缓存。
     *
     * @return 最新首页聚合视图对象
     */
    suspend fun refreshHome(): HomeVo {
        val home = executeApi { apiService.getHome().requireData() }
        snapshotCacheDao.upsert(
            SnapshotCacheEntity(
                cacheKey = KEY_HOME,
                payloadJson = json.encodeToString(home),
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
        return home
    }

    /**
     * 按一级专题与可选二级子目录拉取首页专题导览文章。
     *
     * @param sectionId  一级专题 ID
     * @param subGroupId 可选二级子目录 ID
     * @param limit      最大返回数量
     * @return 精选文章列表
     */
    suspend fun fetchSectionDocs(
        sectionId: String,
        subGroupId: String? = null,
        limit: Int = 6,
    ): List<ShowcaseDocVo> {
        return executeApi {
            apiService.getSectionDocs(
                sectionId = sectionId,
                subGroupId = subGroupId,
                limit = limit.coerceIn(1, 12),
            ).requireData()
        }
    }

    /**
     * 分页拉取首页文章流（支持分类或标签筛选）。
     *
     * @param category 分类名称
     * @param tag      标签名称
     * @param page     页码
     * @param size     每页条数
     * @return 分页文章结果
     */
    suspend fun fetchHomeArticles(
        category: String? = null,
        tag: String? = null,
        page: Int = 1,
        size: Int = 12,
    ): PageVo<RecentDocVo> {
        return executeApi {
            apiService.getHomeArticles(
                category = category,
                tag = tag,
                page = page.coerceIn(1, 50),
                size = size.coerceIn(1, 50),
            ).requireData()
        }
    }

    /**
     * 读取本地缓存的个人阅读进度汇总。
     *
     * @return 缓存的 [ReadProgressSummaryVo] 或 `null`
     */
    suspend fun readCachedProgressSummary(): ReadProgressSummaryVo? {
        val raw = snapshotCacheDao.get(KEY_PROGRESS_SUMMARY)?.payloadJson ?: return null
        return runCatching { json.decodeFromString<ReadProgressSummaryVo>(raw) }.getOrNull()
    }

    /**
     * 刷新个人总体阅读进度汇总并更新本地缓存；刷新前先补发离线暂存进度。
     *
     * @return 最新阅读进度汇总
     */
    suspend fun refreshProgressSummary(): ReadProgressSummaryVo {
        flushPendingProgress()
        val summary = executeApi { apiService.getReadProgressSummary().requireData() }
        snapshotCacheDao.upsert(
            SnapshotCacheEntity(
                cacheKey = KEY_PROGRESS_SUMMARY,
                payloadJson = json.encodeToString(summary),
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
        // 将服务端已知的最近阅读位置也回填到本地进度表，便于进文章时精准恢复
        val now = System.currentTimeMillis()
        for (item in summary.recentReads) {
            val existing = localProgressDao.getByDocId(item.docId)
            if (existing == null || (!existing.pendingSync && item.progressPercent >= existing.progressPercent)) {
                localProgressDao.upsert(
                    LocalReadProgressEntity(
                        docId = item.docId,
                        slug = item.slug,
                        progressPercent = item.progressPercent,
                        lastHeadingId = item.lastHeadingId,
                        pendingSync = false,
                        updatedAtMs = now,
                    ),
                )
            }
        }
        return summary
    }

    /**
     * 读取本地缓存的全站 4 级目录树。
     *
     * @return 缓存目录树列表，无缓存时返回 `null`
     */
    suspend fun readCachedNoteTree(): List<NoteTreeNodeVo>? {
        val raw = snapshotCacheDao.get(KEY_TREE)?.payloadJson ?: return null
        return runCatching { json.decodeFromString<List<NoteTreeNodeVo>>(raw) }.getOrNull()
    }

    /**
     * 刷新全站 4 级目录树并写入本地缓存。
     *
     * @return 最新目录树节点列表
     */
    suspend fun refreshNoteTree(): List<NoteTreeNodeVo> {
        val tree = executeApi { apiService.getNoteTree().requireData() }
        snapshotCacheDao.upsert(
            SnapshotCacheEntity(
                cacheKey = KEY_TREE,
                payloadJson = json.encodeToString(tree),
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
        return tree
    }

    /**
     * 读取本地离线缓存的文章详情（用于无网阅读或有网秒开）。
     *
     * @param slug 文档短路径
     * @return 缓存的文章详情或 `null`
     */
    suspend fun readCachedNote(slug: String): NoteDetailVo? {
        val entity = noteCacheDao.getBySlug(slug) ?: return null
        return runCatching { json.decodeFromString<NoteDetailVo>(entity.detailJson) }.getOrNull()
    }

    /**
     * 从服务端拉取最新文章详情并更新 Room 离线缓存。
     *
     * @param slug 文档短路径
     * @return 最新文章详情
     */
    suspend fun refreshNote(slug: String): NoteDetailVo {
        val detail = executeApi { apiService.getNoteBySlug(slug).requireData() }
        noteCacheDao.upsert(
            NoteCacheEntity(
                slug = detail.slug,
                docId = detail.id,
                title = detail.title,
                excerpt = detail.excerpt,
                category = detail.category,
                tagsText = detail.tags.joinToString(","),
                visibility = detail.visibility,
                content = detail.content,
                detailJson = json.encodeToString(detail),
                updatedAt = detail.updatedAt,
                cachedAtMs = System.currentTimeMillis(),
            ),
        )
        return detail
    }

    /**
     * 查询某篇文章最近记录的本地阅读进度，供打开阅读页自动定位上次位置。
     *
     * @param slug 文档短路径
     * @return 本地阅读进度记录或 `null`
     */
    suspend fun getLocalProgressBySlug(slug: String): LocalReadProgressEntity? =
        localProgressDao.getBySlug(slug)

    /**
     * 记录并上报单篇文章的阅读进度。
     *
     * 总是先写入本地 Room（保障断网也能记住位置），随后尝试实时上报服务端；
     * 若当前断网或上报失败则保留 `pendingSync = true`，待恢复联网后由 [flushPendingProgress] 自动补发。
     *
     * @param docId           文档 ID
     * @param slug            文档短路径
     * @param progressPercent 阅读进度百分比（0..100）
     * @param lastHeadingId   当前停留标题锚点 ID
     */
    suspend fun recordReadProgress(
        docId: String,
        slug: String,
        progressPercent: Int,
        lastHeadingId: String?,
    ) {
        val clamped = progressPercent.coerceIn(0, 100)
        val existing = localProgressDao.getByDocId(docId)
        val mergedPercent = maxOf(existing?.progressPercent ?: 0, clamped)
        val mergedHeading = lastHeadingId?.trim().takeUnless { it.isNullOrEmpty() }
            ?: existing?.lastHeadingId.orEmpty()

        val entity = LocalReadProgressEntity(
            docId = docId,
            slug = slug,
            progressPercent = mergedPercent,
            lastHeadingId = mergedHeading,
            pendingSync = true,
            updatedAtMs = System.currentTimeMillis(),
        )
        localProgressDao.upsert(entity)

        runCatching {
            apiService.upsertReadProgress(
                docId = docId,
                request = UpsertReadProgressRequest(
                    progressPercent = mergedPercent,
                    lastHeadingId = mergedHeading.ifEmpty { null },
                ),
            ).requireData()
            localProgressDao.markSynced(docId)
            ZhiGeLog.d(TAG, "阅读进度已同步：docId=$docId, 进度=$mergedPercent%")
        }.onFailure {
            ZhiGeLog.w(TAG, "离线或网络受限，阅读进度已暂存本地待补发：docId=$docId")
        }
    }

    /**
     * 批量补发离线期间暂存在本地的阅读进度记录。
     */
    suspend fun flushPendingProgress() {
        val pending = localProgressDao.getPendingSync()
        if (pending.isEmpty()) return
        ZhiGeLog.i(TAG, "开始补发离线阅读进度，共 ${pending.size} 条")
        for (item in pending) {
            val ok = runCatching {
                apiService.upsertReadProgress(
                    docId = item.docId,
                    request = UpsertReadProgressRequest(
                        progressPercent = item.progressPercent,
                        lastHeadingId = item.lastHeadingId.ifEmpty { null },
                    ),
                ).requireData()
            }.isSuccess
            if (ok) {
                localProgressDao.markSynced(item.docId)
            } else {
                // 首次失败即停止本轮，避免断网下重复触发多次网络请求
                break
            }
        }
    }

    /**
     * 执行全文检索：优先调用服务端 `/api/search`，网络异常时自动无感降级为 Room 已缓存文章的本地检索。
     *
     * @param query 搜索关键词
     * @param page  页码（1..50）
     * @param size  每页条数（1..50）
     * @return 包含是否离线标识的 [SearchOutcome]
     */
    suspend fun searchWithOfflineFallback(
        query: String,
        page: Int = 1,
        size: Int = 20,
    ): SearchOutcome {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return SearchOutcome(SearchResultVo(query = "", total = 0, page = 1, size = size), isOffline = false)
        }
        return try {
            val online = executeApi {
                apiService.search(
                    query = trimmed,
                    page = page.coerceIn(1, 50),
                    size = size.coerceIn(1, 50),
                ).requireData()
            }
            SearchOutcome(result = online, isOffline = false)
        } catch (ex: Exception) {
            ZhiGeLog.w(TAG, "在线搜索不可用，已自动降级为 Room 本地离线搜索：${ex.message}")
            val offline = searchOfflineCache(trimmed, size.coerceIn(1, 50))
            SearchOutcome(result = offline, isOffline = true)
        }
    }

    /**
     * 仅在本地 Room 缓存文章中执行关键字检索并提取匹配上下文片段。
     *
     * @param query 搜索关键词
     * @param limit 最大返回条数
     * @return 离线检索结果
     */
    suspend fun searchOfflineCache(query: String, limit: Int = 20): SearchResultVo {
        val pattern = "%${query.trim()}%"
        val rows = noteCacheDao.searchOffline(pattern = pattern, limit = limit)
        val hits = rows.map { row ->
            SearchHitVo(
                docId = row.docId,
                slug = row.slug,
                title = row.title,
                snippet = extractOfflineSnippet(row.content, row.excerpt, query),
                visibility = row.visibility,
                updatedAt = row.updatedAt,
            )
        }
        return SearchResultVo(
            query = query,
            total = hits.size.toLong(),
            page = 1,
            size = limit,
            hits = hits,
        )
    }

    /**
     * 统计当前本地离线缓存文章数与数据库、图片缓存总磁盘占用。
     *
     * @return [CacheStats] 缓存统计数据
     */
    suspend fun getCacheStats(): CacheStats {
        val noteCount = noteCacheDao.countAll()
        var totalBytes = 0L
        val ctx = appContext
        if (ctx != null) {
            val dbFile = ctx.getDatabasePath(ZhiGeDatabase.DB_NAME)
            totalBytes += dbFile.takeIf { it.exists() }?.length() ?: 0L
            totalBytes += File(dbFile.path + "-wal").takeIf { it.exists() }?.length() ?: 0L
            totalBytes += File(dbFile.path + "-shm").takeIf { it.exists() }?.length() ?: 0L
            val imageCacheDir = File(ctx.cacheDir, "image_cache")
            totalBytes += directorySizeBytes(imageCacheDir)
        }
        return CacheStats(cachedNoteCount = noteCount, totalBytes = totalBytes)
    }

    /**
     * 清空全部离线缓存（首页/目录快照、文章缓存、AI 历史缓存与图片磁盘缓存），保留用户登录态与待同步阅读进度。
     */
    suspend fun clearAllOfflineCaches() {
        snapshotCacheDao.clearAll()
        noteCacheDao.clearAll()
        aiCacheDao.clearAllSessions()
        aiCacheDao.clearAllMessages()
        appContext?.let { ctx ->
            File(ctx.cacheDir, "image_cache").deleteRecursively()
        }
        ZhiGeLog.i(TAG, "已清空全部离线文章、AI 历史与图片磁盘缓存")
    }

    /**
     * 从离线文章正文中围绕关键词截取一段干净的摘要片段。
     *
     * @param content 正文 Markdown
     * @param excerpt 默认摘要
     * @param query   搜索关键词
     * @return 最长约 140 字的展示片段
     */
    private fun extractOfflineSnippet(content: String, excerpt: String, query: String): String {
        val plain = content
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("[#*>`\\[\\]()]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val idx = plain.indexOf(query, ignoreCase = true)
        if (idx < 0) {
            return excerpt.ifBlank { plain.take(120) }
        }
        val start = (idx - 32).coerceAtLeast(0)
        val end = (idx + query.length + 80).coerceAtMost(plain.length)
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < plain.length) "…" else ""
        return "$prefix${plain.substring(start, end)}$suffix"
    }

    /**
     * 递归统计指定目录占用的磁盘字节数。
     *
     * @param dir 目标目录
     * @return 字节总数
     */
    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.listFiles()?.sumOf { directorySizeBytes(it) } ?: 0L
    }

    companion object {
        private const val TAG = "知阁门户仓库"
        private const val KEY_HOME = "home_vo"
        private const val KEY_TREE = "note_tree"
        private const val KEY_PROGRESS_SUMMARY = "progress_summary"
    }
}
