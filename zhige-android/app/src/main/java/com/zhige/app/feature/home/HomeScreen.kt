package com.zhige.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhige.app.core.network.HomeShowcaseSectionVo
import com.zhige.app.core.network.ReadProgressItemVo
import com.zhige.app.core.network.ReadProgressSummaryVo
import com.zhige.app.core.network.RecentDocVo
import com.zhige.app.core.network.ShowcaseDocVo
import com.zhige.app.ui.components.ZhiGeLoadingState
import com.zhige.app.ui.components.ZhiGeStatusPlaceholder
import com.zhige.app.ui.components.formatShortDate
import com.zhige.app.ui.theme.ZhiGeTheme
import com.zhige.app.ui.theme.deterministicHue
import org.koin.androidx.compose.koinViewModel

/**
 * 知阁移动端首页（紧凑刊头 + 搜索入口 + 阅读进度/继续阅读 + 专题导览 + 分类标签筛选文章流）。
 *
 * @param onOpenSearch 点击顶部搜索栏回调
 * @param onOpenNote   点击任意文章卡片回调（传入 `slug` 与可选定位 `headingId`）
 * @param viewModel    首页状态管理 ViewModel
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenSearch: () -> Unit,
    onOpenNote: (slug: String, headingId: String?) -> Unit,
    viewModel: HomeViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val colors = ZhiGeTheme.colors

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgPage)
            .statusBarsPadding(),
    ) {
        when {
            state.loading && state.home == null -> {
                ZhiGeLoadingState(label = "正在加载知阁首页…")
            }
            state.error != null && state.home == null -> {
                ZhiGeStatusPlaceholder(
                    title = "首页加载失败",
                    subtitle = state.error.orEmpty(),
                    onRetry = { viewModel.refresh(isPullRefresh = false) },
                )
            }
            else -> {
                val home = state.home ?: return@Box
                PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = { viewModel.refresh(isPullRefresh = true) },
                    modifier = Modifier.fillMaxSize(),
                ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 1. 紧凑刊头 + 搜索入口
                    item(key = "header") {
                        HomeBrandHeader(
                            title = home.site.title.ifBlank { "知阁" },
                            tagline = home.site.tagline,
                            totalDocs = home.totalPublishedDocs,
                            isOffline = state.offlineHint,
                            onOpenSearch = onOpenSearch,
                        )
                    }

                    // 2. 个人阅读进度与继续阅读卡片
                    val progress = state.progressSummary
                    if (progress != null && (progress.totalDocCount > 0 || progress.recentReads.isNotEmpty())) {
                        item(key = "progress") {
                            ReadingProgressCard(
                                summary = progress,
                                onContinueRead = { item ->
                                    onOpenNote(item.slug, item.lastHeadingId.takeIf { it.isNotBlank() })
                                },
                            )
                        }
                    }

                    // 3. 一级专题与二级子目录导览面板
                    if (home.showcaseSections.isNotEmpty()) {
                        item(key = "showcase") {
                            ShowcasePanel(
                                sections = home.showcaseSections,
                                activeSectionId = state.activeSectionId,
                                activeSubGroupId = state.activeSubGroupId,
                                docs = state.sectionDocs,
                                loading = state.sectionLoading,
                                onSelectSection = viewModel::selectSection,
                                onSelectSubGroup = viewModel::selectSubGroup,
                                onOpenDoc = { doc -> onOpenNote(doc.slug, null) },
                            )
                        }
                    }

                    // 4. 分类与高频标签筛选栏
                    if (home.articleCategories.isNotEmpty() || home.tagCloud.isNotEmpty()) {
                        item(key = "taxonomy") {
                            TaxonomyFilterSection(
                                categories = home.articleCategories.map { it.name to it.count },
                                tags = home.tagCloud.take(18).map { it.name to it.count },
                                selectedCategory = state.selectedCategory,
                                selectedTag = state.selectedTag,
                                onToggleCategory = viewModel::toggleCategory,
                                onToggleTag = viewModel::toggleTag,
                                onClear = viewModel::clearArticleFilter,
                            )
                        }
                    }

                    // 5. 文章流标题栏
                    item(key = "feed_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val feedTitle = when {
                                state.selectedCategory != null -> "分类：${state.selectedCategory}"
                                state.selectedTag != null -> "标签：#${state.selectedTag}"
                                else -> "最新文章"
                            }
                            Text(
                                text = feedTitle,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = "共 ${state.articleTotal} 篇",
                                fontSize = 12.sp,
                                color = colors.textMuted,
                            )
                        }
                    }

                    // 6. 文章流卡片列表
                    itemsIndexed(
                        items = state.articles,
                        key = { idx, doc -> "${idx}_${doc.id.ifBlank { doc.slug }}" },
                    ) { _, doc ->
                        ArticleFeedCard(
                            doc = doc,
                            onClick = { onOpenNote(doc.slug, null) },
                        )
                    }

                    // 7. 分页加载更多
                    if (state.hasMoreArticles) {
                        item(key = "load_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                OutlinedButton(
                                    onClick = viewModel::loadMoreArticles,
                                    enabled = !state.loadingMore,
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(
                                        text = if (state.loadingMore) "正在加载…" else "加载更多文章",
                                        color = colors.accent,
                                    )
                                }
                            }
                        }
                    }

                    item(key = "bottom_spacer") {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }
        }
    }
    }
}

/**
 * 首页紧凑品牌刊头与伪装搜索框入口。
 */
@Composable
private fun HomeBrandHeader(
    title: String,
    tagline: String,
    totalDocs: Int,
    isOffline: Boolean,
    onOpenSearch: () -> Unit,
) {
    val colors = ZhiGeTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.accentSoft)
                        .border(1.dp, colors.accent.copy(alpha = 0.25f), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoStories,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column {
                    Text(
                        text = title,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (tagline.isNotBlank()) {
                        Text(
                            text = tagline,
                            fontSize = 12.sp,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (isOffline) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.warn.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = colors.warn,
                        modifier = Modifier.size(13.dp),
                    )
                    Text("离线缓存", fontSize = 11.sp, color = colors.warn)
                }
            } else {
                Text(
                    text = "$totalDocs 篇笔记",
                    fontSize = 12.sp,
                    color = colors.textMuted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.bgMuted)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        // 全局搜索触发栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.bgCanvas)
                .border(1.dp, colors.borderDefault, RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenSearch)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "搜索",
                tint = colors.textMuted,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "搜索笔记标题、正文内容或关键词…",
                fontSize = 14.sp,
                color = colors.textFaint,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * 首页个人阅读进度与「继续阅读」横向速达卡片。
 */
@Composable
private fun ReadingProgressCard(
    summary: ReadProgressSummaryVo,
    onContinueRead: (ReadProgressItemVo) -> Unit,
) {
    val colors = ZhiGeTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.bgCanvas)
            .border(1.dp, colors.borderDefault, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "学习与阅读进度",
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
            )
            Text(
                text = "${summary.overallPercent}%（已读 ${summary.readDocCount}/${summary.totalDocCount}）",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colors.accent,
            )
        }
        LinearProgressIndicator(
            progress = { (summary.overallPercent.coerceIn(0, 100)) / 100f },
            color = colors.accent,
            trackColor = colors.bgMuted,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape),
        )

        if (summary.recentReads.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(
                    items = summary.recentReads,
                    key = { idx, item -> "${idx}_${item.docId}" },
                ) { _, item ->
                    Column(
                        modifier = Modifier
                            .width(196.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.bgSubtle)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                            .clickable { onContinueRead(item) }
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = item.title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.sectionTitle.ifBlank { "继续阅读" },
                                fontSize = 11.sp,
                                color = colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${item.progressPercent}%",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.accent,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 首页专题导览面板（一级专题切换 + 二级子目录筛选 + 精选卡片列表）。
 */
@Composable
private fun ShowcasePanel(
    sections: List<HomeShowcaseSectionVo>,
    activeSectionId: String?,
    activeSubGroupId: String?,
    docs: List<ShowcaseDocVo>,
    loading: Boolean,
    onSelectSection: (String) -> Unit,
    onSelectSubGroup: (String?) -> Unit,
    onOpenDoc: (ShowcaseDocVo) -> Unit,
) {
    val colors = ZhiGeTheme.colors
    val activeSection = sections.firstOrNull { it.id == activeSectionId } ?: sections.first()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.bgCanvas)
            .border(1.dp, colors.borderDefault, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "专题导览",
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary,
        )

        // 一级专题横向标签
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            sections.forEach { section ->
                val selected = section.id == activeSection.id
                val hue = colors.deterministicHue(section.title)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) hue.copy(alpha = 0.14f) else colors.bgSubtle)
                        .border(
                            width = 1.dp,
                            color = if (selected) hue.copy(alpha = 0.45f) else colors.borderSubtle,
                            shape = RoundedCornerShape(8.dp),
                        )
                        .clickable { onSelectSection(section.id) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = "${section.title} (${section.docCount})",
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) hue else colors.textSecondary,
                    )
                }
            }
        }

        // 二级子目录筛选胶囊
        if (activeSection.subGroups.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SubGroupChip(
                    label = "全部",
                    selected = activeSubGroupId == null,
                    onClick = { onSelectSubGroup(null) },
                )
                activeSection.subGroups.forEach { sub ->
                    SubGroupChip(
                        label = "${sub.title} (${sub.docCount})",
                        selected = activeSubGroupId == sub.id,
                        onClick = { onSelectSubGroup(sub.id) },
                    )
                }
            }
        }

        // 专题精选文章列表
        if (loading) {
            Text(
                text = "正在切换专题文章…",
                fontSize = 12.5.sp,
                color = colors.textMuted,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else if (docs.isEmpty()) {
            Text(
                text = "该专题下暂无已发布文章",
                fontSize = 12.5.sp,
                color = colors.textMuted,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                docs.forEach { doc ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.bgSubtle)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                            .clickable { onOpenDoc(doc) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = doc.title,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (doc.excerpt.isNotBlank()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = doc.excerpt,
                                    fontSize = 12.5.sp,
                                    color = colors.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = colors.textFaint,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 二级子目录筛选小胶囊。
 */
@Composable
private fun SubGroupChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = ZhiGeTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.accentSoft else colors.bgMuted)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.accent else colors.textSecondary,
        )
    }
}

/**
 * 首页分类与高频标签横向筛选区。
 */
@Composable
private fun TaxonomyFilterSection(
    categories: List<Pair<String, Int>>,
    tags: List<Pair<String, Int>>,
    selectedCategory: String?,
    selectedTag: String?,
    onToggleCategory: (String) -> Unit,
    onToggleTag: (String) -> Unit,
    onClear: () -> Unit,
) {
    val colors = ZhiGeTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (categories.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selectedCategory != null || selectedTag != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.bgMuted)
                            .clickable(onClick = onClear)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text("重置筛选", fontSize = 12.sp, color = colors.textSecondary)
                    }
                }
                categories.forEach { (name, count) ->
                    val selected = selectedCategory == name
                    val hue = colors.deterministicHue(name)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) hue.copy(alpha = 0.16f) else colors.bgCanvas)
                            .border(
                                1.dp,
                                if (selected) hue else colors.borderDefault,
                                RoundedCornerShape(8.dp),
                            )
                            .clickable { onToggleCategory(name) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "$name · $count",
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) hue else colors.textSecondary,
                        )
                    }
                }
            }
        }
        if (tags.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                tags.forEach { (name, _) ->
                    val selected = selectedTag == name
                    val hue = colors.deterministicHue("tag:$name")
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) hue.copy(alpha = 0.15f) else colors.bgMuted)
                            .clickable { onToggleTag(name) }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "#$name",
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) hue else colors.textMuted,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 首页文章流单条卡片视图。
 */
@Composable
private fun ArticleFeedCard(
    doc: RecentDocVo,
    onClick: () -> Unit,
) {
    val colors = ZhiGeTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.bgCanvas)
            .border(1.dp, colors.borderDefault, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (doc.visibility.equals("PRIVATE", ignoreCase = true)) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "私密文章",
                    tint = colors.warn,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = doc.title,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }

        if (doc.excerpt.isNotBlank()) {
            Text(
                text = doc.excerpt,
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                color = colors.textSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val metaParts = buildList {
                if (doc.category.isNotBlank()) add(doc.category)
                else if (doc.parentPath.isNotEmpty()) add(doc.parentPath.joinToString(" / "))
                if (doc.wordCount > 0) add("${doc.wordCount} 字")
                val date = formatShortDate(doc.lastPublishedAt ?: doc.updatedAt)
                if (date.isNotBlank()) add(date)
            }
            Text(
                text = metaParts.joinToString(" · "),
                fontSize = 11.5.sp,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (doc.tags.isNotEmpty()) {
                Text(
                    text = doc.tags.take(2).joinToString(" ") { "#$it" },
                    fontSize = 11.sp,
                    color = colors.accent,
                    maxLines = 1,
                )
            }
        }
    }
}
