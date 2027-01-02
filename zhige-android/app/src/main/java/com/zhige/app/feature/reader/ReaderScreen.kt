package com.zhige.app.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhige.app.core.network.DocNavLinkVo
import com.zhige.app.core.network.NoteDetailVo
import com.zhige.app.feature.tree.NoteTreeListContent
import com.zhige.app.feature.tree.flattenTree
import com.zhige.app.markdown.TocEntry
import com.zhige.app.markdown.ui.MarkdownBlockView
import com.zhige.app.markdown.ui.MarkdownCallbacks
import com.zhige.app.ui.components.FullscreenImagePreviewDialog
import com.zhige.app.ui.components.ZhiGeLoadingState
import com.zhige.app.ui.components.ZhiGeStatusPlaceholder
import com.zhige.app.ui.components.formatShortDate
import com.zhige.app.ui.components.openExternalUrl
import com.zhige.app.ui.theme.ReaderFontScale
import com.zhige.app.ui.theme.ZhiGeTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

/**
 * 知阁沉浸式全屏文章阅读页（无底栏，宽屏居中限宽 720dp，支持左侧目录抽屉、右侧大纲联动、
 * 字号实时调节、问本文 AI、图片缩放、自动进度恢复与上下篇 DFS 导航）。
 *
 * @param slug             目标文章 Slug
 * @param initialHeadingId 可选初始定位标题锚点 ID
 * @param fontScale        当前正文字号档位
 * @param onChangeFontScale 切换正文字号档位回调
 * @param onBack           返回上一页回调
 * @param onOpenNote       切换至另一篇文章回调
 * @param onAskAiForDoc    点击「问本文 AI」回调（传入 `docId`, `slug`, `title`）
 * @param viewModel        阅读页 ViewModel
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    slug: String,
    initialHeadingId: String?,
    fontScale: ReaderFontScale,
    onChangeFontScale: (ReaderFontScale) -> Unit,
    onBack: () -> Unit,
    onOpenNote: (slug: String, headingId: String?) -> Unit,
    onAskAiForDoc: (docId: String, docSlug: String, docTitle: String) -> Unit,
    viewModel: ReaderViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val colors = ZhiGeTheme.colors
    val context = LocalContext.current
    val toolbarArgb = colors.bgCanvas.toArgb()
    val scope = rememberCoroutineScope()

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val listState = rememberLazyListState()
    var showTocSheet by remember { mutableStateOf(false) }
    var showFontMenu by remember { mutableStateOf(false) }
    var previewImage by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(slug, initialHeadingId) {
        viewModel.loadArticle(slug, initialHeadingId)
    }

    // 正文顶部元信息占用 1 个 item（索引 0），块级 AST 从索引 1 开始
    val headerItemOffset = 1

    // 首次加载或外部指定章节锚点时自动平滑定位
    LaunchedEffect(state.document, state.targetHeadingId, state.resumePercent) {
        val doc = state.document ?: return@LaunchedEffect
        val targetHeading = state.targetHeadingId
        if (!targetHeading.isNullOrBlank()) {
            val match = doc.toc.firstOrNull { it.id == targetHeading }
            if (match != null) {
                listState.scrollToItem(headerItemOffset + match.blockIndex)
            }
            viewModel.consumeScrollTarget()
        } else if (state.resumePercent in 5..99 && doc.blocks.isNotEmpty()) {
            val targetIdx = ((doc.blocks.size * state.resumePercent) / 100)
                .coerceIn(0, doc.blocks.lastIndex)
            listState.scrollToItem(headerItemOffset + targetIdx)
            viewModel.consumeScrollTarget()
        }
    }

    // 持续监听滚动进度与当前视野对应的大纲章节
    LaunchedEffect(state.document) {
        val doc = state.document ?: return@LaunchedEffect
        snapshotFlow {
            val firstIdx = listState.firstVisibleItemIndex
            val lastIdx = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: firstIdx
            val total = (doc.blocks.size + 1).coerceAtLeast(1)
            val lastBlockIndex = doc.blocks.size.coerceAtLeast(1)
            val percent = if (lastIdx >= lastBlockIndex) {
                100
            } else {
                ((firstIdx.toFloat() / total.toFloat()) * 100f).toInt().coerceIn(0, 99)
            }
            val blockCursor = (firstIdx - headerItemOffset).coerceAtLeast(0)
            val activeToc = doc.toc.lastOrNull { it.blockIndex <= blockCursor } ?: doc.toc.firstOrNull()
            percent to activeToc?.id
        }
            .distinctUntilChanged()
            .collect { (percent, headingId) ->
                viewModel.onScrollProgress(percent, headingId)
            }
    }

    val drawerRows = remember(state.treeRoots, state.treeExpandedIds) {
        flattenTree(state.treeRoots, state.treeExpandedIds)
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = colors.bgCanvas,
                modifier = Modifier.widthIn(max = 310.dp),
            ) {
                Text(
                    text = "全站目录",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )
                HorizontalDivider(color = colors.borderSubtle)
                NoteTreeListContent(
                    rows = drawerRows,
                    activeSlug = state.slug,
                    onToggleExpand = viewModel::toggleTreeNode,
                    onClickNode = { node ->
                        when (node.nodeType.uppercase()) {
                            "LINK" -> node.externalUrl?.let { openExternalUrl(context, it, toolbarArgb) }
                            "DOC" -> if (node.readable) {
                                scope.launch { drawerState.close() }
                                if (node.slug != state.slug) {
                                    onOpenNote(node.slug, null)
                                }
                            }
                            else -> viewModel.toggleTreeNode(node.id)
                        }
                    },
                    modifier = Modifier.fillMaxHeight(),
                )
            }
        },
    ) {
        Scaffold(
            containerColor = colors.bgCanvas,
            topBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TopAppBar(
                        expandedHeight = 56.dp,
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = colors.bgCanvas,
                            titleContentColor = colors.textPrimary,
                        ),
                        navigationIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = onBack) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "返回",
                                        tint = colors.textPrimary,
                                    )
                                }
                                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Menu,
                                        contentDescription = "打开全站目录",
                                        tint = colors.textSecondary,
                                    )
                                }
                            }
                        },
                        title = {
                            Text(
                                text = state.detail?.title.orEmpty(),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        actions = {
                            val detail = state.detail
                            if (detail != null) {
                                IconButton(
                                    onClick = { onAskAiForDoc(detail.id, detail.slug, detail.title) },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoAwesome,
                                        contentDescription = "AI 问本文",
                                        tint = colors.accent,
                                    )
                                }
                            }
                            if (!state.document?.toc.isNullOrEmpty()) {
                                IconButton(onClick = { showTocSheet = true }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.List,
                                        contentDescription = "文章大纲",
                                        tint = colors.textSecondary,
                                    )
                                }
                            }
                            Box {
                                IconButton(onClick = { showFontMenu = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.FormatSize,
                                        contentDescription = "字号调节",
                                        tint = colors.textSecondary,
                                    )
                                }
                                DropdownMenu(
                                    expanded = showFontMenu,
                                    onDismissRequest = { showFontMenu = false },
                                ) {
                                    ReaderFontScale.entries.forEach { option ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = if (option == fontScale) "✓ 字号：${option.label}" else "   字号：${option.label}",
                                                    fontWeight = if (option == fontScale) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (option == fontScale) colors.accent else colors.textPrimary,
                                                )
                                            },
                                            onClick = {
                                                onChangeFontScale(option)
                                                showFontMenu = false
                                            },
                                        )
                                    }
                                }
                            }
                        },
                    )
                    HorizontalDivider(color = colors.borderSubtle)
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding()),
                contentAlignment = Alignment.TopCenter,
            ) {
                when {
                    state.loading && state.detail == null -> {
                        ZhiGeLoadingState(label = "正在排版文章正文…")
                    }
                    state.error != null && state.detail == null -> {
                        ZhiGeStatusPlaceholder(
                            title = "文章加载失败",
                            subtitle = state.error.orEmpty(),
                            onRetry = { viewModel.loadArticle(slug, initialHeadingId) },
                        )
                    }
                    else -> {
                        val detail = state.detail ?: return@Box
                        val doc = state.document ?: return@Box
                        val callbacks = remember(toolbarArgb) {
                            MarkdownCallbacks(
                                onImageClick = { url, alt -> previewImage = url to alt },
                                onInternalNoteClick = { targetSlug, targetHeading ->
                                    onOpenNote(targetSlug, targetHeading)
                                },
                                onExternalLinkClick = { url ->
                                    openExternalUrl(context, url, toolbarArgb)
                                },
                            )
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .widthIn(max = 720.dp)
                                .fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 18.dp,
                                end = 18.dp,
                                top = 12.dp,
                                bottom = 24.dp + innerPadding.calculateBottomPadding(),
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            // 0. 文章头部元信息与面包屑
                            item(key = "article_header") {
                                ArticleMetaHeader(
                                    detail = detail,
                                    isOffline = state.offlineHint,
                                    onBreadcrumbClick = { crumbSlug -> onOpenNote(crumbSlug, null) },
                                )
                            }

                            // 1..N. 原生 Compose AST 逐块渲染
                            itemsIndexed(
                                items = doc.blocks,
                                key = { index, _ -> "blk_${detail.slug}_$index" },
                            ) { _, block ->
                                MarkdownBlockView(
                                    block = block,
                                    fontScale = fontScale,
                                    callbacks = callbacks,
                                )
                            }

                            // 底部上一篇 / 下一篇 DFS 导航卡片
                            if (detail.prevDoc != null || detail.nextDoc != null) {
                                item(key = "prev_next_nav") {
                                    Column {
                                        Spacer(modifier = Modifier.height(14.dp))
                                        HorizontalDivider(color = colors.borderDefault)
                                        Spacer(modifier = Modifier.height(14.dp))
                                        PrevNextNavBar(
                                            prev = detail.prevDoc,
                                            next = detail.nextDoc,
                                            onNavigate = { targetSlug -> onOpenNote(targetSlug, null) },
                                        )
                                        Spacer(modifier = Modifier.height(24.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 文章大纲 BottomSheet
    if (showTocSheet) {
        val tocList = state.document?.toc.orEmpty()
        ModalBottomSheet(
            onDismissRequest = { showTocSheet = false },
            containerColor = colors.bgElevated,
        ) {
            TocBottomSheetContent(
                toc = tocList,
                activeHeadingId = state.activeHeadingId,
                onSelect = { entry ->
                    showTocSheet = false
                    scope.launch {
                        listState.animateScrollToItem(headerItemOffset + entry.blockIndex)
                    }
                },
            )
        }
    }

    // 全屏图片缩放预览弹窗
    previewImage?.let { (url, alt) ->
        FullscreenImagePreviewDialog(
            imageUrl = url,
            alt = alt,
            onDismiss = { previewImage = null },
        )
    }
}

/**
 * 正文顶部面包屑、主标题、发布时间/字数/版本号/私密标识与离线提示头。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArticleMetaHeader(
    detail: NoteDetailVo,
    isOffline: Boolean,
    onBreadcrumbClick: (String) -> Unit,
) {
    val colors = ZhiGeTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (detail.breadcrumbs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                detail.breadcrumbs.forEachIndexed { idx, crumb ->
                    if (idx > 0) {
                        Text("/", fontSize = 12.sp, color = colors.textFaint)
                    }
                    Text(
                        text = crumb.title,
                        fontSize = 12.sp,
                        color = if (crumb.readable) colors.accent else colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (crumb.readable) {
                            Modifier.clickable { onBreadcrumbClick(crumb.slug) }
                        } else {
                            Modifier
                        },
                    )
                }
            }
        }

        Text(
            text = detail.title,
            fontSize = 24.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary,
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (detail.visibility.equals("PRIVATE", ignoreCase = true)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.warn.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = colors.warn,
                        modifier = Modifier.size(12.dp),
                    )
                    Text("私密", fontSize = 11.sp, color = colors.warn)
                }
            }
            if (isOffline) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.bgMuted)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(12.dp),
                    )
                    Text("离线副本", fontSize = 11.sp, color = colors.textMuted)
                }
            }
            val meta = buildList {
                val date = formatShortDate(detail.lastPublishedAt ?: detail.updatedAt)
                if (date.isNotBlank()) add(date)
                if (detail.wordCount > 0) add("${detail.wordCount} 字")
                if (detail.currentVersionNo > 0) add("v${detail.currentVersionNo}")
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(text = meta, fontSize = 12.sp, color = colors.textMuted)
            }
        }

        if (detail.tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                detail.tags.take(8).forEach { tag ->
                    Text(
                        text = "#$tag",
                        fontSize = 11.5.sp,
                        color = colors.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.accentSoft)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        HorizontalDivider(color = colors.borderSubtle)
    }
}

/**
 * 文章底部「上一篇 / 下一篇」DFS 导航卡片栏。
 */
@Composable
private fun PrevNextNavBar(
    prev: DocNavLinkVo?,
    next: DocNavLinkVo?,
    onNavigate: (String) -> Unit,
) {
    val colors = ZhiGeTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (prev != null) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.bgSubtle)
                    .border(1.dp, colors.borderDefault, RoundedCornerShape(12.dp))
                    .clickable { onNavigate(prev.slug) }
                    .padding(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(14.dp),
                    )
                    Text("上一篇", fontSize = 11.5.sp, color = colors.textMuted)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = prev.title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }

        if (next != null) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.bgSubtle)
                    .border(1.dp, colors.borderDefault, RoundedCornerShape(12.dp))
                    .clickable { onNavigate(next.slug) }
                    .padding(12.dp),
                horizontalAlignment = Alignment.End,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("下一篇", fontSize = 11.5.sp, color = colors.textMuted)
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = next.title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                )
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

/**
 * 文章大纲 BottomSheet 列表（按 H2–H4 缩进并高亮当前阅读章节）。
 */
@Composable
private fun TocBottomSheetContent(
    toc: List<TocEntry>,
    activeHeadingId: String?,
    onSelect: (TocEntry) -> Unit,
) {
    val colors = ZhiGeTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = "文章大纲（${toc.size}）",
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary,
            modifier = Modifier.padding(bottom = 10.dp),
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            itemsIndexed(items = toc, key = { idx, item -> "${idx}_${item.id}" }) { _, entry ->
                val active = entry.id == activeHeadingId
                val indentDp = ((entry.level - 2).coerceAtLeast(0) * 16).dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = indentDp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (active) colors.accentSoft else colors.bgElevated)
                        .clickable { onSelect(entry) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry.title,
                        fontSize = if (entry.level == 2) 14.sp else 13.sp,
                        fontWeight = if (active || entry.level == 2) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) colors.accent else colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}
