package com.zhige.app.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zhige.app.core.log.ZhiGeLog
import com.zhige.app.core.network.HomeVo
import com.zhige.app.core.network.ReadProgressSummaryVo
import com.zhige.app.core.network.RecentDocVo
import com.zhige.app.core.network.ShowcaseDocVo
import com.zhige.app.data.repository.PortalRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 首页 UI 状态模型。
 *
 * @property loading            首次加载中状态
 * @property refreshing         下拉刷新状态
 * @property offlineHint        当前是否正在展示离线缓存数据
 * @property error              无缓存且刷新失败时的中文错误提示
 * @property home               首页聚合数据
 * @property progressSummary    个人总体阅读进度与最近阅读
 * @property activeSectionId    当前选中的一级专题 ID
 * @property activeSubGroupId   当前选中的二级子目录 ID（为空表示全部）
 * @property sectionDocs        当前专题导览展示的精选文章列表
 * @property sectionLoading     切换专题或子目录加载中
 * @property selectedCategory   当前文章流筛选分类
 * @property selectedTag        当前文章流筛选标签
 * @property articles           文章流列表
 * @property articlePage        当前已加载页码
 * @property articleTotal       筛选条件下文章总数
 * @property loadingMore        分页加载更多中
 */
data class HomeUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val offlineHint: Boolean = false,
    val error: String? = null,
    val home: HomeVo? = null,
    val progressSummary: ReadProgressSummaryVo? = null,
    val activeSectionId: String? = null,
    val activeSubGroupId: String? = null,
    val sectionDocs: List<ShowcaseDocVo> = emptyList(),
    val sectionLoading: Boolean = false,
    val selectedCategory: String? = null,
    val selectedTag: String? = null,
    val articles: List<RecentDocVo> = emptyList(),
    val articlePage: Int = 1,
    val articleTotal: Long = 0L,
    val loadingMore: Boolean = false,
) {
    /** 是否还有更多分页文章可加载。 */
    val hasMoreArticles: Boolean
        get() = articles.size < articleTotal
}

/**
 * 首页聚合与筛选状态管理 ViewModel，内置 Stale-While-Revalidate 本地秒开策略。
 *
 * @property portalRepository 门户数据仓库
 */
class HomeViewModel(
    private val portalRepository: PortalRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())

    /** 对外暴露的只读首页状态流。 */
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        loadInitial()
    }

    /**
     * 先加载 Room 缓存秒开界面，再并发拉取最新首页数据与阅读进度汇总。
     */
    fun loadInitial() {
        viewModelScope.launch {
            val cachedHome = portalRepository.readCachedHome()
            val cachedProgress = portalRepository.readCachedProgressSummary()
            if (cachedHome != null) {
                val firstSection = cachedHome.showcaseSections.firstOrNull()
                _uiState.update {
                    it.copy(
                        loading = false,
                        home = cachedHome,
                        progressSummary = cachedProgress,
                        activeSectionId = firstSection?.id,
                        sectionDocs = firstSection?.featuredDocs.orEmpty(),
                        articles = cachedHome.recentDocs,
                        articleTotal = cachedHome.totalPublishedDocs.toLong(),
                    )
                }
            }
            refresh(isPullRefresh = false)
        }
    }

    /**
     * 刷新首页聚合数据与个人阅读进度。
     *
     * @param isPullRefresh 是否由下拉刷新触发
     */
    fun refresh(isPullRefresh: Boolean = true) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    refreshing = isPullRefresh,
                    loading = it.home == null,
                    error = null,
                )
            }
            val homeDeferred = async { runCatching { portalRepository.refreshHome() } }
            val progressDeferred = async { runCatching { portalRepository.refreshProgressSummary() } }

            val homeResult = homeDeferred.await()
            val progressResult = progressDeferred.await()

            homeResult.onSuccess { home ->
                val prev = _uiState.value
                val targetSection = home.showcaseSections.firstOrNull { it.id == prev.activeSectionId }
                    ?: home.showcaseSections.firstOrNull()
                val keepFilter = prev.selectedCategory != null || prev.selectedTag != null
                _uiState.update {
                    it.copy(
                        loading = false,
                        refreshing = false,
                        offlineHint = false,
                        error = null,
                        home = home,
                        progressSummary = progressResult.getOrNull() ?: it.progressSummary,
                        activeSectionId = targetSection?.id,
                        activeSubGroupId = null,
                        sectionDocs = targetSection?.featuredDocs.orEmpty(),
                        articles = if (keepFilter) it.articles else home.recentDocs,
                        articlePage = if (keepFilter) it.articlePage else 1,
                        articleTotal = if (keepFilter) it.articleTotal else home.totalPublishedDocs.toLong(),
                    )
                }
                if (keepFilter) {
                    loadFilteredArticles(prev.selectedCategory, prev.selectedTag, page = 1)
                }
            }.onFailure { err ->
                ZhiGeLog.w(TAG, "刷新首页数据失败：${err.message}")
                _uiState.update { state ->
                    state.copy(
                        loading = false,
                        refreshing = false,
                        offlineHint = state.home != null,
                        error = if (state.home == null) err.message ?: "首页加载失败，请稍后重试" else null,
                    )
                }
            }
        }
    }

    /**
     * 切换一级专题导览选项卡。
     *
     * @param sectionId 一级专题 ID
     */
    fun selectSection(sectionId: String) {
        val section = _uiState.value.home?.showcaseSections?.firstOrNull { it.id == sectionId } ?: return
        _uiState.update {
            it.copy(
                activeSectionId = section.id,
                activeSubGroupId = null,
                sectionDocs = section.featuredDocs,
                sectionLoading = false,
            )
        }
    }

    /**
     * 在当前一级专题下按二级子目录筛选精选文章。
     *
     * @param subGroupId 二级子目录 ID，`null` 表示显示整个专题精选
     */
    fun selectSubGroup(subGroupId: String?) {
        val sectionId = _uiState.value.activeSectionId ?: return
        if (subGroupId == null) {
            selectSection(sectionId)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(activeSubGroupId = subGroupId, sectionLoading = true) }
            runCatching {
                portalRepository.fetchSectionDocs(sectionId = sectionId, subGroupId = subGroupId, limit = 6)
            }.onSuccess { docs ->
                _uiState.update { it.copy(sectionDocs = docs, sectionLoading = false) }
            }.onFailure {
                _uiState.update { it.copy(sectionLoading = false) }
            }
        }
    }

    /**
     * 切换文章流分类筛选（再次点击已选分类则取消筛选）。
     *
     * @param category 分类名
     */
    fun toggleCategory(category: String) {
        val next = if (_uiState.value.selectedCategory == category) null else category
        _uiState.update { it.copy(selectedCategory = next, selectedTag = null) }
        loadFilteredArticles(category = next, tag = null, page = 1)
    }

    /**
     * 切换文章流标签筛选（再次点击已选标签则取消筛选）。
     *
     * @param tag 标签名
     */
    fun toggleTag(tag: String) {
        val next = if (_uiState.value.selectedTag == tag) null else tag
        _uiState.update { it.copy(selectedTag = next, selectedCategory = null) }
        loadFilteredArticles(category = null, tag = next, page = 1)
    }

    /**
     * 清除全部文章筛选并还原最新文章流。
     */
    fun clearArticleFilter() {
        val home = _uiState.value.home
        _uiState.update {
            it.copy(
                selectedCategory = null,
                selectedTag = null,
                articles = home?.recentDocs.orEmpty(),
                articlePage = 1,
                articleTotal = home?.totalPublishedDocs?.toLong() ?: 0L,
            )
        }
    }

    /**
     * 加载下一页文章流数据。
     */
    fun loadMoreArticles() {
        val s = _uiState.value
        if (s.loadingMore || !s.hasMoreArticles) return
        loadFilteredArticles(
            category = s.selectedCategory,
            tag = s.selectedTag,
            page = s.articlePage + 1,
        )
    }

    /**
     * 执行指定页码的分类/标签筛选分页拉取。
     */
    private fun loadFilteredArticles(category: String?, tag: String?, page: Int) {
        viewModelScope.launch {
            _uiState.update { it.copy(loadingMore = true) }
            runCatching {
                portalRepository.fetchHomeArticles(category = category, tag = tag, page = page, size = 12)
            }.onSuccess { pageVo ->
                _uiState.update { prev ->
                    val merged = if (page <= 1) pageVo.records else prev.articles + pageVo.records
                    prev.copy(
                        articles = merged,
                        articlePage = page,
                        articleTotal = pageVo.total,
                        loadingMore = false,
                    )
                }
            }.onFailure { err ->
                ZhiGeLog.w(TAG, "加载首页分页文章失败：${err.message}")
                _uiState.update { it.copy(loadingMore = false) }
            }
        }
    }

    companion object {
        private const val TAG = "知阁首页VM"
    }
}
