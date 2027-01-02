package com.zhige.app.feature.tree

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhige.app.core.network.NoteTreeNodeVo
import com.zhige.app.ui.components.ZhiGeLoadingState
import com.zhige.app.ui.components.ZhiGeStatusPlaceholder
import com.zhige.app.ui.components.openExternalUrl
import com.zhige.app.ui.theme.ZhiGeTheme
import org.koin.androidx.compose.koinViewModel

/**
 * 全站 4 级知识库目录 Tab 页面。
 *
 * @param onOpenNote 点击文档节点回调
 * @param viewModel  目录树 ViewModel
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TreeScreen(
    onOpenNote: (slug: String) -> Unit,
    viewModel: TreeViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val colors = ZhiGeTheme.colors
    val context = LocalContext.current
    val toolbarArgb = colors.bgCanvas.toArgb()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgPage),
    ) {
        // 顶部标题与展开/折叠操作栏（背景延伸至状态栏下方，避免顶部断层与双重留白）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.bgCanvas)
                .statusBarsPadding()
                .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "知识目录",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )
                if (state.offlineHint) {
                    Text(
                        text = "离线模式 · 显示最近缓存目录",
                        fontSize = 11.5.sp,
                        color = colors.warn,
                    )
                }
            }
            Row {
                IconButton(onClick = viewModel::expandAll) {
                    Icon(
                        imageVector = Icons.Rounded.UnfoldMore,
                        contentDescription = "展开全部目录",
                        tint = colors.textSecondary,
                    )
                }
                IconButton(onClick = viewModel::collapseAll) {
                    Icon(
                        imageVector = Icons.Rounded.UnfoldLess,
                        contentDescription = "折叠全部目录",
                        tint = colors.textSecondary,
                    )
                }
            }
        }

        // 目录内快速筛选框
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.bgCanvas)
                .padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            OutlinedTextField(
                value = state.filterQuery,
                onValueChange = viewModel::onFilterChange,
                placeholder = { Text("过滤目录标题…", fontSize = 13.5.sp) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.borderDefault,
                    focusedContainerColor = colors.bgSubtle,
                    unfocusedContainerColor = colors.bgSubtle,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        when {
            state.loading && state.roots.isEmpty() -> {
                ZhiGeLoadingState(label = "正在加载知识库目录…")
            }
            state.error != null && state.roots.isEmpty() -> {
                ZhiGeStatusPlaceholder(
                    title = "目录加载失败",
                    subtitle = state.error.orEmpty(),
                    onRetry = { viewModel.refresh(isPullRefresh = false) },
                )
            }
            else -> {
                PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = { viewModel.refresh(isPullRefresh = true) },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    NoteTreeListContent(
                        rows = state.visibleRows,
                        activeSlug = null,
                        onToggleExpand = viewModel::toggleExpand,
                        onClickNode = { node ->
                            when (node.nodeType.uppercase()) {
                                "LINK" -> node.externalUrl?.let { openExternalUrl(context, it, toolbarArgb) }
                                "DOC" -> if (node.readable) onOpenNote(node.slug)
                                else -> viewModel.toggleExpand(node.id)
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * 可复用的 4 级目录树列表组件，同时供「目录」Tab 与沉浸式阅读页「左侧目录抽屉」复用。
 *
 * @param rows           扁平化后的可见目录行列表
 * @param activeSlug     当前正在阅读的文章 Slug（高亮当前节点）
 * @param onToggleExpand 切换节点展开/折叠回调
 * @param onClickNode    点击节点回调
 */
@Composable
fun NoteTreeListContent(
    rows: List<FlatTreeRow>,
    activeSlug: String?,
    onToggleExpand: (String) -> Unit,
    onClickNode: (NoteTreeNodeVo) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ZhiGeTheme.colors
    if (rows.isEmpty()) {
        ZhiGeStatusPlaceholder(
            title = "暂无匹配目录",
            subtitle = "可尝试清空过滤词或下拉刷新",
            modifier = modifier,
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(items = rows, key = { idx, row -> "${idx}_${row.node.id}" }) { _, row ->
            val node = row.node
            val isActive = !activeSlug.isNullOrBlank() && node.slug == activeSlug
            val isGroup = node.nodeType.equals("GROUP", ignoreCase = true)
            val isLink = node.nodeType.equals("LINK", ignoreCase = true)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (row.depth * 16).dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isActive) colors.accentSoft else Color.Transparent)
                    .border(
                        width = if (isActive) 1.dp else 0.dp,
                        color = if (isActive) colors.accent.copy(alpha = 0.35f) else Color.Transparent,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .clickable { onClickNode(node) }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (row.hasChildren) {
                    Icon(
                        imageVector = if (row.expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                        contentDescription = if (row.expanded) "折叠子目录" else "展开子目录",
                        tint = colors.textMuted,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { onToggleExpand(node.id) },
                    )
                } else {
                    Spacer(modifier = Modifier.width(20.dp))
                }

                Spacer(modifier = Modifier.width(6.dp))

                Icon(
                    imageVector = when {
                        isLink -> Icons.AutoMirrored.Rounded.OpenInNew
                        isGroup && row.expanded -> Icons.Rounded.FolderOpen
                        isGroup -> Icons.Rounded.Folder
                        else -> Icons.Rounded.Description
                    },
                    contentDescription = null,
                    tint = when {
                        isActive -> colors.accent
                        isGroup -> colors.calloutWarning
                        isLink -> colors.calloutInfo
                        else -> colors.textMuted
                    },
                    modifier = Modifier.size(18.dp),
                )

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = node.title,
                    fontSize = 14.sp,
                    fontWeight = if (isActive || isGroup) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isActive) colors.accent else colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                if (node.visibility.equals("PRIVATE", ignoreCase = true)) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "私密文档",
                        tint = colors.warn,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}
