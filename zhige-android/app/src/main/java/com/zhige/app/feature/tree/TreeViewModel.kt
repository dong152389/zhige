package com.zhige.app.feature.tree

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zhige.app.core.log.ZhiGeLog
import com.zhige.app.core.network.NoteTreeNodeVo
import com.zhige.app.data.repository.PortalRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 目录树扁平化展示行模型，供 `LazyColumn` 高效渲染 4 级嵌套树。
 *
 * @property node        原始目录节点数据
 * @property depth       展示缩进层级（从 0 开始）
 * @property hasChildren 是否包含子节点
 * @property expanded    当前是否处于展开态
 */
data class FlatTreeRow(
    val node: NoteTreeNodeVo,
    val depth: Int,
    val hasChildren: Boolean,
    val expanded: Boolean,
)

/**
 * 目录页 UI 状态模型。
 *
 * @property loading     首次加载状态
 * @property refreshing  下拉刷新状态
 * @property offlineHint 是否正在显示离线缓存目录
 * @property error       错误文案
 * @property roots       原始目录树根节点列表
 * @property expandedIds 已展开节点 ID 集合
 * @property filterQuery 本地目录过滤词
 */
data class TreeUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val offlineHint: Boolean = false,
    val error: String? = null,
    val roots: List<NoteTreeNodeVo> = emptyList(),
    val expandedIds: Set<String> = emptySet(),
    val filterQuery: String = "",
) {
    /**
     * 计算当前展开状态与过滤词对应的扁平化目录行列表。
     */
    val visibleRows: List<FlatTreeRow>
        get() = flattenTree(roots, expandedIds, filterQuery.trim())
}

/**
 * 将嵌套目录树按展开状态与关键词过滤展开为扁平列表。
 *
 * @param nodes       当前层节点列表
 * @param expandedIds 已展开节点 ID 集合
 * @param query       可选过滤关键词（非空时自动展开命中路径）
 * @return 扁平化展示行列表
 */
fun flattenTree(
    nodes: List<NoteTreeNodeVo>,
    expandedIds: Set<String>,
    query: String = "",
): List<FlatTreeRow> {
    val result = mutableListOf<FlatTreeRow>()

    fun matchesSubtree(node: NoteTreeNodeVo): Boolean {
        if (query.isEmpty()) return true
        if (node.title.contains(query, ignoreCase = true)) return true
        return node.children.any { matchesSubtree(it) }
    }

    fun dfs(list: List<NoteTreeNodeVo>, depth: Int) {
        for (node in list) {
            if (!matchesSubtree(node)) continue
            val hasChildren = node.children.isNotEmpty()
            val isExpanded = if (query.isNotEmpty()) true else node.id in expandedIds
            result += FlatTreeRow(
                node = node,
                depth = depth,
                hasChildren = hasChildren,
                expanded = isExpanded,
            )
            if (hasChildren && isExpanded) {
                dfs(node.children, depth + 1)
            }
        }
    }

    dfs(nodes, 0)
    return result
}

/**
 * 全站 4 级目录树 ViewModel（支持本地秒开、下拉刷新、展开/折叠全部与关键词快速过滤）。
 *
 * @property portalRepository 门户数据仓库
 */
class TreeViewModel(
    private val portalRepository: PortalRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TreeUiState())

    /** 对外暴露的只读目录状态流。 */
    val uiState: StateFlow<TreeUiState> = _uiState.asStateFlow()

    init {
        loadInitial()
    }

    /**
     * 先加载 Room 缓存秒开目录树，再异步拉取最新全站目录树。
     */
    private fun loadInitial() {
        viewModelScope.launch {
            val cached = portalRepository.readCachedNoteTree()
            if (cached != null) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        roots = cached,
                        expandedIds = defaultExpandedIds(cached),
                    )
                }
            }
            refresh(isPullRefresh = false)
        }
    }

    /**
     * 刷新全站目录树数据。
     *
     * @param isPullRefresh 是否为下拉刷新触发
     */
    fun refresh(isPullRefresh: Boolean = true) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    refreshing = isPullRefresh,
                    loading = it.roots.isEmpty(),
                    error = null,
                )
            }
            runCatching { portalRepository.refreshNoteTree() }
                .onSuccess { roots ->
                    _uiState.update { prev ->
                        val nextExpanded = if (prev.expandedIds.isEmpty()) {
                            defaultExpandedIds(roots)
                        } else {
                            prev.expandedIds
                        }
                        prev.copy(
                            loading = false,
                            refreshing = false,
                            offlineHint = false,
                            error = null,
                            roots = roots,
                            expandedIds = nextExpanded,
                        )
                    }
                }
                .onFailure { err ->
                    ZhiGeLog.w(TAG, "刷新目录树失败：${err.message}")
                    _uiState.update { prev ->
                        prev.copy(
                            loading = false,
                            refreshing = false,
                            offlineHint = prev.roots.isNotEmpty(),
                            error = if (prev.roots.isEmpty()) err.message ?: "目录加载失败" else null,
                        )
                    }
                }
        }
    }

    /**
     * 切换单个分组或父文档节点的展开/折叠态。
     *
     * @param nodeId 节点 ID
     */
    fun toggleExpand(nodeId: String) {
        _uiState.update { prev ->
            val next = if (nodeId in prev.expandedIds) {
                prev.expandedIds - nodeId
            } else {
                prev.expandedIds + nodeId
            }
            prev.copy(expandedIds = next)
        }
    }

    /**
     * 展开全站所有带子节点的目录。
     */
    fun expandAll() {
        val allIds = mutableSetOf<String>()
        fun collect(nodes: List<NoteTreeNodeVo>) {
            for (n in nodes) {
                if (n.children.isNotEmpty()) {
                    allIds += n.id
                    collect(n.children)
                }
            }
        }
        collect(_uiState.value.roots)
        _uiState.update { it.copy(expandedIds = allIds) }
    }

    /**
     * 折叠全部目录节点。
     */
    fun collapseAll() {
        _uiState.update { it.copy(expandedIds = emptySet()) }
    }

    /**
     * 更新本地目录快速过滤词。
     *
     * @param query 过滤关键词
     */
    fun onFilterChange(query: String) {
        _uiState.update { it.copy(filterQuery = query) }
    }

    /**
     * 默认展开一级根节点，使目录初次展示清晰且不冗长。
     */
    private fun defaultExpandedIds(roots: List<NoteTreeNodeVo>): Set<String> =
        roots.filter { it.children.isNotEmpty() }.map { it.id }.toSet()

    companion object {
        private const val TAG = "知阁目录VM"
    }
}
