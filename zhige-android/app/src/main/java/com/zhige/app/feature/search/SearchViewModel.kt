package com.zhige.app.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zhige.app.core.network.SearchHitVo
import com.zhige.app.data.local.UserPreferencesStore
import com.zhige.app.data.repository.PortalRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 全文搜索页 UI 状态模型。
 *
 * @property query       当前搜索词
 * @property searching   检索进行中状态
 * @property isOffline   当前结果是否来自断网后的 Room 本地降级搜索
 * @property hits        命中文章列表
 * @property total       总命中数
 * @property history     最近搜索历史关键词列表
 * @property hasSearched 是否已经执行过至少一次搜索
 */
data class SearchUiState(
    val query: String = "",
    val searching: Boolean = false,
    val isOffline: Boolean = false,
    val hits: List<SearchHitVo> = emptyList(),
    val total: Long = 0L,
    val history: List<String> = emptyList(),
    val hasSearched: Boolean = false,
)

/**
 * 全文检索 ViewModel（300ms 输入防抖 + 本地搜索历史 + 断网自动降级 Room 离线检索）。
 *
 * @property portalRepository 门户数据仓库
 * @property preferencesStore 偏好存储器（读写最近搜索历史）
 */
class SearchViewModel(
    private val portalRepository: PortalRepository,
    private val preferencesStore: UserPreferencesStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())

    /** 对外暴露的只读搜索页状态流。 */
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var debounceJob: Job? = null

    init {
        viewModelScope.launch {
            preferencesStore.preferencesFlow.collect { prefs ->
                _uiState.update { it.copy(history = prefs.searchHistory) }
            }
        }
    }

    /**
     * 更新搜索框输入，自动触发 300ms 防抖检索。
     *
     * @param value 最新关键词
     */
    fun onQueryChange(value: String) {
        _uiState.update { it.copy(query = value) }
        debounceJob?.cancel()
        if (value.trim().isEmpty()) {
            _uiState.update {
                it.copy(
                    searching = false,
                    hits = emptyList(),
                    total = 0L,
                    hasSearched = false,
                    isOffline = false,
                )
            }
            return
        }
        debounceJob = viewModelScope.launch {
            delay(300)
            executeSearch(value.trim(), recordHistory = false)
        }
    }

    /**
     * 立即提交搜索并将关键词写入本地搜索历史。
     */
    fun submitSearch() {
        val keyword = _uiState.value.query.trim()
        if (keyword.isEmpty()) return
        debounceJob?.cancel()
        viewModelScope.launch {
            executeSearch(keyword, recordHistory = true)
        }
    }

    /**
     * 点击历史记录词条立即搜索。
     *
     * @param keyword 历史关键词
     */
    fun selectHistory(keyword: String) {
        _uiState.update { it.copy(query = keyword) }
        debounceJob?.cancel()
        viewModelScope.launch {
            executeSearch(keyword, recordHistory = true)
        }
    }

    /**
     * 记录当前点击结果对应的搜索词历史。
     */
    fun recordCurrentQueryHistory() {
        val keyword = _uiState.value.query.trim()
        if (keyword.isEmpty()) return
        viewModelScope.launch {
            preferencesStore.recordSearchKeyword(keyword)
        }
    }

    /**
     * 清空全部搜索历史。
     */
    fun clearHistory() {
        viewModelScope.launch {
            preferencesStore.clearSearchHistory()
        }
    }

    /**
     * 执行带离线降级的全文检索。
     */
    private suspend fun executeSearch(keyword: String, recordHistory: Boolean) {
        _uiState.update { it.copy(searching = true) }
        if (recordHistory) {
            preferencesStore.recordSearchKeyword(keyword)
        }
        val outcome = portalRepository.searchWithOfflineFallback(query = keyword, page = 1, size = 30)
        _uiState.update {
            it.copy(
                searching = false,
                isOffline = outcome.isOffline,
                hits = outcome.result.hits,
                total = outcome.result.total,
                hasSearched = true,
            )
        }
    }
}
