package com.zhige.app.feature.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zhige.app.core.log.ZhiGeLog
import com.zhige.app.core.network.NoteDetailVo
import com.zhige.app.core.network.NoteTreeNodeVo
import com.zhige.app.data.repository.PortalRepository
import com.zhige.app.markdown.InlineNode
import com.zhige.app.markdown.MarkdownBlock
import com.zhige.app.markdown.MarkdownDocument
import com.zhige.app.markdown.MarkdownParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 沉浸式文章阅读页 UI 状态模型。
 *
 * @property slug             当前文档 Slug
 * @property loading          初次加载状态
 * @property offlineHint      是否正在阅读本地离线缓存版本
 * @property error            无缓存且加载失败时的错误提示
 * @property detail           文档阅读详情
 * @property document         解析后的原生 Markdown AST 与大纲索引
 * @property treeRoots        供左侧目录抽屉展示的全站目录树
 * @property treeExpandedIds  目录抽屉展开节点集合
 * @property activeHeadingId  当前可视区域高亮的大纲锚点 ID
 * @property targetHeadingId  待自动滚动定位的目标锚点 ID（来自 AI 引用、继续阅读或本地进度恢复）
 * @property resumePercent    若无锚点时的回退百分比恢复位置（0..100）
 */
data class ReaderUiState(
    val slug: String = "",
    val loading: Boolean = true,
    val offlineHint: Boolean = false,
    val error: String? = null,
    val detail: NoteDetailVo? = null,
    val document: MarkdownDocument? = null,
    val treeRoots: List<NoteTreeNodeVo> = emptyList(),
    val treeExpandedIds: Set<String> = emptySet(),
    val activeHeadingId: String? = null,
    val targetHeadingId: String? = null,
    val resumePercent: Int = 0,
)

/**
 * 沉浸式文章阅读页 ViewModel：负责 SWR 文章加载、AST 解析、阅读位置恢复与节流进度上报。
 *
 * @property portalRepository 门户数据仓库
 */
class ReaderViewModel(
    private val portalRepository: PortalRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReaderUiState())

    /** 对外暴露的只读阅读页状态流。 */
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var progressSyncJob: Job? = null
    private var lastSyncedPercent: Int = -1
    private var lastSyncedHeading: String? = null

    /**
     * 加载指定 Slug 文章：优先秒开 Room 离线缓存，同时后台拉取最新正文与目录树。
     *
     * @param slug            目标文档 Slug
     * @param explicitHeading 可选显式指定定位的章节锚点 ID（如来自 AI 引用卡片）
     */
    fun loadArticle(slug: String, explicitHeading: String? = null) {
        if (slug.isBlank()) return
        progressSyncJob?.cancel()
        lastSyncedPercent = -1
        lastSyncedHeading = null

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    slug = slug,
                    loading = true,
                    error = null,
                    offlineHint = false,
                    targetHeadingId = explicitHeading,
                )
            }

            // 加载目录树供左侧抽屉使用
            launch { loadDrawerTree(slug) }

            // 查询本地已保存的阅读位置，以便重进文章时自动定位
            val localProgress = portalRepository.getLocalProgressBySlug(slug)
            val resolvedHeading = explicitHeading?.takeIf { it.isNotBlank() }
                ?: localProgress?.lastHeadingId?.takeIf { it.isNotBlank() }
            val resolvedPercent = if (explicitHeading.isNullOrBlank()) {
                localProgress?.progressPercent ?: 0
            } else {
                0
            }

            // 1. 先尝试 Room 缓存秒开
            val cached = portalRepository.readCachedNote(slug)
            if (cached != null) {
                val parsed = parseMarkdownSafely(cached.content)
                _uiState.update {
                    it.copy(
                        loading = false,
                        detail = cached,
                        document = parsed,
                        activeHeadingId = resolvedHeading ?: parsed.toc.firstOrNull()?.id,
                        targetHeadingId = resolvedHeading,
                        resumePercent = resolvedPercent,
                    )
                }
            }

            // 2. 静默拉取服务端最新版本
            runCatching { portalRepository.refreshNote(slug) }
                .onSuccess { fresh ->
                    val parsed = parseMarkdownSafely(fresh.content)
                    _uiState.update { prev ->
                        val keepScrollTarget = if (prev.detail == null) resolvedHeading else null
                        prev.copy(
                            loading = false,
                            offlineHint = false,
                            error = null,
                            detail = fresh,
                            document = parsed,
                            activeHeadingId = prev.activeHeadingId ?: resolvedHeading ?: parsed.toc.firstOrNull()?.id,
                            targetHeadingId = keepScrollTarget,
                            resumePercent = if (prev.detail == null) resolvedPercent else 0,
                        )
                    }
                }
                .onFailure { err ->
                    ZhiGeLog.w(TAG, "加载文章 [$slug] 远端失败：${err.message}")
                    _uiState.update { prev ->
                        prev.copy(
                            loading = false,
                            offlineHint = prev.detail != null,
                            error = if (prev.detail == null) err.message ?: "文章加载失败，请稍后重试" else null,
                        )
                    }
                }
        }
    }

    /**
     * 消费一次性自动滚动定位指令，避免重组时重复跳转。
     */
    fun consumeScrollTarget() {
        _uiState.update { it.copy(targetHeadingId = null, resumePercent = 0) }
    }

    /**
     * 响应用户滚动位置变化：更新当前高亮 TOC 标题，并以 1500ms 防抖记录和上报阅读进度。
     *
     * @param percent         当前阅读百分比（0..100）
     * @param activeHeadingId 当前视野中最接近顶部的章节锚点 ID
     */
    fun onScrollProgress(percent: Int, activeHeadingId: String?) {
        val clamped = percent.coerceIn(0, 100)
        if (activeHeadingId != null && activeHeadingId != _uiState.value.activeHeadingId) {
            _uiState.update { it.copy(activeHeadingId = activeHeadingId) }
        }
        val doc = _uiState.value.detail ?: return
        if (clamped == lastSyncedPercent && activeHeadingId == lastSyncedHeading) return

        progressSyncJob?.cancel()
        progressSyncJob = viewModelScope.launch {
            delay(1500)
            lastSyncedPercent = clamped
            lastSyncedHeading = activeHeadingId
            portalRepository.recordReadProgress(
                docId = doc.id,
                slug = doc.slug,
                progressPercent = clamped,
                lastHeadingId = activeHeadingId,
            )
        }
    }

    /**
     * 切换左侧目录抽屉的节点展开状态。
     *
     * @param nodeId 节点 ID
     */
    fun toggleTreeNode(nodeId: String) {
        _uiState.update { prev ->
            val next = if (nodeId in prev.treeExpandedIds) {
                prev.treeExpandedIds - nodeId
            } else {
                prev.treeExpandedIds + nodeId
            }
            prev.copy(treeExpandedIds = next)
        }
    }

    /**
     * 加载左侧抽屉目录树并自动展开包含当前文章的祖先路径。
     */
    private suspend fun loadDrawerTree(activeSlug: String) {
        val cached = portalRepository.readCachedNoteTree()
        if (cached != null) {
            _uiState.update {
                it.copy(
                    treeRoots = cached,
                    treeExpandedIds = collectAncestorIds(cached, activeSlug) + cached.map { r -> r.id },
                )
            }
        }
        runCatching { portalRepository.refreshNoteTree() }.onSuccess { fresh ->
            _uiState.update {
                it.copy(
                    treeRoots = fresh,
                    treeExpandedIds = collectAncestorIds(fresh, activeSlug) + fresh.map { r -> r.id },
                )
            }
        }
    }

    /**
     * 查找包含目标文章的所有祖先分组 ID 以便自动展开抽屉路径。
     */
    private fun collectAncestorIds(nodes: List<NoteTreeNodeVo>, targetSlug: String): Set<String> {
        val path = mutableSetOf<String>()
        fun dfs(list: List<NoteTreeNodeVo>): Boolean {
            for (n in list) {
                if (n.slug == targetSlug) return true
                if (n.children.isNotEmpty() && dfs(n.children)) {
                    path += n.id
                    return true
                }
            }
            return false
        }
        dfs(nodes)
        return path
    }

    /**
     * 在后台计算线程安全解析 Markdown 正文；即便极端超长或异常语法导致解析失败也优雅降级为纯文本段落，绝不闪退。
     *
     * @param content 原始 Markdown 正文
     * @return 解析后的 [MarkdownDocument]
     */
    private suspend fun parseMarkdownSafely(content: String): MarkdownDocument =
        withContext(Dispatchers.Default) {
            try {
                MarkdownParser.parse(content)
            } catch (ex: Throwable) {
                ZhiGeLog.e(TAG, "Markdown 解析发生异常，已降级为纯文本展示：${ex.message}", ex)
                MarkdownDocument(
                    blocks = listOf(MarkdownBlock.Paragraph(listOf(InlineNode.Text(content)))),
                    toc = emptyList(),
                )
            }
        }

    companion object {
        private const val TAG = "知阁阅读VM"
    }
}
