package com.zhige.app.markdown.ui

import android.content.ClipData
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Help
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ElectricBolt
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.zhige.app.core.network.NetworkFactory
import com.zhige.app.markdown.CardImgListItem
import com.zhige.app.markdown.CardListItem
import com.zhige.app.markdown.InlineNode
import com.zhige.app.markdown.MarkdownBlock
import com.zhige.app.markdown.MarkdownDocument
import com.zhige.app.markdown.MarkdownParser
import com.zhige.app.markdown.SyntaxHighlighter
import com.zhige.app.markdown.TableColumnAlign
import com.zhige.app.markdown.TextAlignmentMode
import com.zhige.app.ui.theme.ReaderFontScale
import com.zhige.app.ui.theme.ZhiGeColors
import com.zhige.app.ui.theme.ZhiGeTheme
import com.zhige.app.ui.theme.parseHexColor
import com.zhige.app.ui.theme.resolveCalloutColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 渲染器外部交互回调集合（图片缩放、站内文章跳转、外链打开）。
 *
 * @property onImageClick        点击图片时触发，传入完整解析后的图片 URL 与描述文案
 * @property onInternalNoteClick 点击站内笔记链接（`/notes/{slug}` 或 `/pages/{id}`）时触发
 * @property onExternalLinkClick 点击外链时触发（建议拉起 Chrome Custom Tabs）
 */
data class MarkdownCallbacks(
    val onImageClick: (url: String, alt: String) -> Unit = { _, _ -> },
    val onInternalNoteClick: (slug: String, headingId: String?) -> Unit = { _, _ -> },
    val onExternalLinkClick: (url: String) -> Unit = {},
)

/**
 * 渲染完整 Markdown 字符串为纯原生 Compose 组件树（适用于 AI 对话气泡等非长列表场景）。
 *
 * @param markdown  原始 Markdown 文本
 * @param fontScale 阅读字号缩放倍率
 * @param callbacks 链接与图片交互回调
 * @param modifier  外部修饰符
 */
@Composable
fun NativeMarkdownContent(
    markdown: String,
    fontScale: ReaderFontScale = ReaderFontScale.MEDIUM,
    callbacks: MarkdownCallbacks = MarkdownCallbacks(),
    modifier: Modifier = Modifier,
) {
    val document = remember(markdown) { MarkdownParser.parseSafely(markdown) }
    SelectionContainer(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            document.blocks.forEach { block ->
                MarkdownBlockView(
                    block = block,
                    fontScale = fontScale,
                    textAlign = TextAlign.Start,
                    callbacks = callbacks,
                )
            }
        }
    }
}

/**
 * 渲染单个顶层或嵌套 [MarkdownBlock] 节点，供阅读页 `LazyColumn` 逐块虚拟化渲染或递归嵌套使用。
 *
 * @param block     AST 块节点
 * @param fontScale 正文字号档位
 * @param textAlign 外层容器透传的对齐方式
 * @param callbacks 图片与链接点击回调
 */
@Composable
fun MarkdownBlockView(
    block: MarkdownBlock,
    fontScale: ReaderFontScale = ReaderFontScale.MEDIUM,
    textAlign: TextAlign = TextAlign.Start,
    callbacks: MarkdownCallbacks = MarkdownCallbacks(),
) {
    val colors = ZhiGeTheme.colors
    val scale = fontScale.scale

    when (block) {
        is MarkdownBlock.Heading -> HeadingBlockView(block, scale, textAlign, callbacks)
        is MarkdownBlock.Paragraph -> ParagraphBlockView(block, scale, textAlign, callbacks)
        is MarkdownBlock.CodeBlock -> CodeBlockCard(block, scale)
        is MarkdownBlock.CodeGroup -> CodeGroupCard(block, scale)
        is MarkdownBlock.Mermaid -> OfflineMermaidBlockView(block.source, colors.isDark)
        is MarkdownBlock.MathBlock -> OfflineMathBlockView(block.latex, colors.isDark)
        is MarkdownBlock.Callout -> CalloutCard(block, fontScale, callbacks)
        is MarkdownBlock.AlignContainer -> {
            val mappedAlign = when (block.alignment) {
                TextAlignmentMode.LEFT -> TextAlign.Start
                TextAlignmentMode.CENTER -> TextAlign.Center
                TextAlignmentMode.RIGHT -> TextAlign.End
                TextAlignmentMode.JUSTIFY -> TextAlign.Justify
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                block.children.forEach { child ->
                    MarkdownBlockView(child, fontScale, mappedAlign, callbacks)
                }
            }
        }
        is MarkdownBlock.BlockQuote -> BlockQuoteView(block, fontScale, callbacks)
        is MarkdownBlock.ListBlock -> ListBlockView(block, fontScale, callbacks)
        is MarkdownBlock.Table -> TableBlockView(block, scale, callbacks)
        MarkdownBlock.ThematicBreak -> {
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                thickness = 1.dp,
                color = colors.borderDefault,
            )
        }
        is MarkdownBlock.ImageBlock -> ImageBlockCard(block, callbacks)
        is MarkdownBlock.VideoCard -> VideoLinkCard(block.url, callbacks)
        is MarkdownBlock.CardList -> CardListGrid(block.items, callbacks)
        is MarkdownBlock.CardImgList -> CardImgListGrid(block.items, callbacks)
    }
}

/**
 * 标题块视图（容器内标题降级为紧凑加粗样式，顶层 H2 附带柔和下分割线）。
 */
@Composable
private fun HeadingBlockView(
    block: MarkdownBlock.Heading,
    scale: Float,
    textAlign: TextAlign,
    callbacks: MarkdownCallbacks,
) {
    val colors = ZhiGeTheme.colors
    val baseSize = when {
        block.insideContainer -> 15.5f
        block.level == 1 -> 23f
        block.level == 2 -> 19.5f
        block.level == 3 -> 17f
        block.level == 4 -> 15.5f
        else -> 14.5f
    }
    val annotated = buildInlineAnnotatedString(block.inlines, colors, callbacks)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = if (block.insideContainer) 4.dp else if (block.level <= 2) 14.dp else 8.dp,
                bottom = 2.dp,
            ),
    ) {
        SelectionContainer {
            Text(
                text = annotated,
                fontSize = (baseSize * scale).sp,
                lineHeight = (baseSize * 1.42f * scale).sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (!block.insideContainer && block.level == 2) {
            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.borderSubtle)
        }
    }
}

/**
 * 段落文本视图（支持行内样式、公式简写标记、彩色高亮、划词复制与链接点击拦截）。
 */
@Composable
private fun ParagraphBlockView(
    block: MarkdownBlock.Paragraph,
    scale: Float,
    textAlign: TextAlign,
    callbacks: MarkdownCallbacks,
) {
    val colors = ZhiGeTheme.colors
    val annotated = buildInlineAnnotatedString(block.inlines, colors, callbacks)
    SelectionContainer {
        Text(
            text = annotated,
            fontSize = (15.5f * scale).sp,
            lineHeight = (26.5f * scale).sp,
            color = colors.textPrimary,
            textAlign = textAlign,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * 增强代码块卡片：支持语言/文件名标签、一键复制反馈、行号、高亮行与横向流畅滚动。
 */
@Composable
private fun CodeBlockCard(
    block: MarkdownBlock.CodeBlock,
    scale: Float,
) {
    val colors = ZhiGeTheme.colors
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    val lines = remember(block.code) { block.code.split('\n') }
    val titleText = block.label?.takeIf { it.isNotBlank() }
        ?: block.language.takeIf { it.isNotBlank() }?.uppercase()
        ?: "TEXT"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.codeBg)
            .border(1.dp, colors.borderDefault, RoundedCornerShape(10.dp)),
    ) {
        // 代码块顶栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.codeHeader)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = titleText,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    color = colors.textSecondary,
                )
                if (!block.label.isNullOrBlank() && block.language.isNotBlank()) {
                    Text(
                        text = block.language.lowercase(),
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = colors.textMuted,
                    )
                }
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        scope.launch {
                            clipboard.setClipEntry(
                                ClipEntry(ClipData.newPlainText("zhige_code", block.code)),
                            )
                            copied = true
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = "复制代码",
                    tint = if (copied) colors.ok else colors.textMuted,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = if (copied) "已复制" else "复制",
                    fontSize = 11.sp,
                    color = if (copied) colors.ok else colors.textMuted,
                )
            }
        }

        // 代码主体（行号 + 语法高亮 + 行高亮背景 + 横向滚动）
        val scrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
                .padding(vertical = 10.dp),
        ) {
            val lineNumWidth = (lines.size.toString().length.coerceAtLeast(2) * 9 + 14).dp
            lines.forEachIndexed { idx, lineText ->
                val lineNo = idx + 1
                val isHighlighted = lineNo in block.highlightLines
                val highlightedLine = remember(lineText, block.language, colors.isDark) {
                    SyntaxHighlighter.highlightLine(lineText, block.language, colors.isDark)
                }
                Row(
                    modifier = Modifier
                        .background(if (isHighlighted) colors.accentSoft else Color.Transparent)
                        .padding(horizontal = 10.dp, vertical = 1.5.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = lineNo.toString(),
                        fontSize = (12f * scale).sp,
                        lineHeight = (19f * scale).sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (isHighlighted) colors.accent else colors.textFaint,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .width(lineNumWidth)
                            .padding(end = 10.dp),
                    )
                    Text(
                        text = highlightedLine,
                        fontSize = (13f * scale).sp,
                        lineHeight = (19f * scale).sp,
                        fontFamily = FontFamily.Monospace,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * `::: code-group` 多标签代码分组视图。
 */
@Composable
private fun CodeGroupCard(
    group: MarkdownBlock.CodeGroup,
    scale: Float,
) {
    val colors = ZhiGeTheme.colors
    var selectedTab by remember(group) { mutableIntStateOf(0) }
    val safeIndex = selectedTab.coerceIn(0, (group.tabs.size - 1).coerceAtLeast(0))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, colors.borderDefault, RoundedCornerShape(10.dp))
            .background(colors.codeBg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.codeHeader)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            group.tabs.forEachIndexed { idx, tab ->
                val active = idx == safeIndex
                val tabTitle = tab.label?.takeIf { it.isNotBlank() }
                    ?: tab.language.takeIf { it.isNotBlank() }
                    ?: "标签 ${idx + 1}"
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (active) colors.bgCanvas else Color.Transparent)
                        .border(
                            width = if (active) 1.dp else 0.dp,
                            color = if (active) colors.borderDefault else Color.Transparent,
                            shape = RoundedCornerShape(6.dp),
                        )
                        .clickable { selectedTab = idx }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = tabTitle,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) colors.accent else colors.textSecondary,
                    )
                }
            }
        }
        if (group.tabs.isNotEmpty()) {
            CodeBlockCard(group.tabs[safeIndex], scale)
        }
    }
}

/**
 * 知阁 V2 Callout / `::: details` 折叠容器视图（支持嵌套、11 种色板、20 种内置图标与 Emoji）。
 */
@Composable
private fun CalloutCard(
    callout: MarkdownBlock.Callout,
    fontScale: ReaderFontScale,
    callbacks: MarkdownCallbacks,
) {
    val colors = ZhiGeTheme.colors
    val accentColor = resolveCalloutColor(callout.colorToken, colors.isDark) ?: when (callout.preset) {
        "tip" -> colors.calloutTip
        "info" -> colors.calloutInfo
        "note", "theorem" -> colors.calloutNote
        "warning" -> colors.calloutWarning
        "danger" -> colors.calloutDanger
        else -> colors.accent
    }
    var expanded by remember(callout) { mutableStateOf(!callout.collapsible) }

    // 使用 drawBehind 绘制左侧语义色竖条，完全避免 IntrinsicSize.Min 与子容器内 horizontalScroll / AnimatedVisibility / AndroidView 冲突引发的闪退
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(accentColor.copy(alpha = if (colors.isDark) 0.12f else 0.06f))
            .border(1.dp, accentColor.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
            .drawBehind {
                drawRect(
                    color = accentColor,
                    topLeft = Offset.Zero,
                    size = Size(3.5.dp.toPx(), size.height),
                )
            }
            .padding(start = 15.5.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!callout.hideTitle || callout.collapsible) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (callout.collapsible) {
                            Modifier.clickable { expanded = !expanded }
                        } else {
                            Modifier
                        },
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    val iconToken = callout.iconToken
                    if (!iconToken.isNullOrBlank()) {
                        val vector = mapCalloutIcon(iconToken)
                        if (vector != null) {
                            Icon(
                                imageVector = vector,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(16.dp),
                            )
                        } else {
                            Text(text = iconToken, fontSize = 14.sp)
                        }
                    }
                    Text(
                        text = callout.title.ifBlank { "详情" },
                        fontSize = (14.5f * fontScale.scale).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor,
                    )
                }
                if (callout.collapsible) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "收起" else "展开",
                        tint = accentColor,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                callout.children.forEach { child ->
                    MarkdownBlockView(child, fontScale, TextAlign.Start, callbacks)
                }
            }
        }
    }
}

/**
 * 经典 Markdown 引用块视图（使用 drawBehind 绘制左竖条，兼容任意嵌套块与横向滚动组件）。
 */
@Composable
private fun BlockQuoteView(
    block: MarkdownBlock.BlockQuote,
    fontScale: ReaderFontScale,
    callbacks: MarkdownCallbacks,
) {
    val colors = ZhiGeTheme.colors
    val barColor = colors.borderStrong
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.bgSubtle)
            .drawBehind {
                drawRect(
                    color = barColor,
                    topLeft = Offset.Zero,
                    size = Size(3.5.dp.toPx(), size.height),
                )
            }
            .padding(start = 15.5.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        block.children.forEach { child ->
            MarkdownBlockView(child, fontScale, TextAlign.Start, callbacks)
        }
    }
}

/**
 * 有序、无序与 GFM 任务列表视图。
 */
@Composable
private fun ListBlockView(
    block: MarkdownBlock.ListBlock,
    fontScale: ReaderFontScale,
    callbacks: MarkdownCallbacks,
) {
    val colors = ZhiGeTheme.colors
    val scale = fontScale.scale
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        block.items.forEachIndexed { idx, item ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .padding(top = 2.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    when {
                        item.checked != null -> {
                            Text(
                                text = if (item.checked) "☑" else "☐",
                                fontSize = (15f * scale).sp,
                                color = if (item.checked) colors.ok else colors.textMuted,
                            )
                        }
                        block.ordered -> {
                            Text(
                                text = "${block.startNumber + idx}.",
                                fontSize = (14.5f * scale).sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.accent,
                            )
                        }
                        else -> {
                            Text(
                                text = "•",
                                fontSize = (16f * scale).sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.accent,
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val annotated = buildInlineAnnotatedString(item.inlines, colors, callbacks)
                    Text(
                        text = annotated,
                        fontSize = (15.5f * scale).sp,
                        lineHeight = (25f * scale).sp,
                        color = colors.textPrimary,
                    )
                    item.children.forEach { child ->
                        MarkdownBlockView(child, fontScale, TextAlign.Start, callbacks)
                    }
                }
            }
        }
    }
}

/**
 * GFM 表格横向可滚动视图。
 */
@Composable
private fun TableBlockView(
    table: MarkdownBlock.Table,
    scale: Float,
    callbacks: MarkdownCallbacks,
) {
    val colors = ZhiGeTheme.colors
    val scrollState = rememberScrollState()
    val borderDefault = colors.borderDefault
    val borderSubtle = colors.borderSubtle

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .border(1.dp, borderDefault, RoundedCornerShape(10.dp))
            .horizontalScroll(scrollState),
    ) {
        // 表头行（通过 drawBehind 绘制底边框，避免 HorizontalDivider 在无界横向滚动中触发约束异常）
        Row(
            modifier = Modifier
                .background(colors.bgMuted)
                .drawBehind {
                    drawLine(
                        color = borderDefault,
                        start = Offset(0f, size.height),
                        end = Offset(size.width, size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
                .padding(vertical = 8.dp),
        ) {
            table.headers.forEachIndexed { colIdx, cellInlines ->
                val align = when (table.alignments.getOrNull(colIdx)) {
                    TableColumnAlign.CENTER -> TextAlign.Center
                    TableColumnAlign.RIGHT -> TextAlign.End
                    else -> TextAlign.Start
                }
                Text(
                    text = buildInlineAnnotatedString(cellInlines, colors, callbacks),
                    fontSize = (13.5f * scale).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary,
                    textAlign = align,
                    modifier = Modifier
                        .widthIn(min = 104.dp, max = 260.dp)
                        .padding(horizontal = 12.dp),
                )
            }
        }

        // 数据行
        table.rows.forEachIndexed { rowIdx, rowCells ->
            val drawBottom = rowIdx < table.rows.lastIndex
            Row(
                modifier = Modifier
                    .background(if (rowIdx % 2 == 1) colors.bgSubtle else colors.bgCanvas)
                    .drawBehind {
                        if (drawBottom) {
                            drawLine(
                                color = borderSubtle,
                                start = Offset(0f, size.height),
                                end = Offset(size.width, size.height),
                                strokeWidth = 0.6.dp.toPx(),
                            )
                        }
                    }
                    .padding(vertical = 8.dp),
            ) {
                rowCells.forEachIndexed { colIdx, cellInlines ->
                    val align = when (table.alignments.getOrNull(colIdx)) {
                        TableColumnAlign.CENTER -> TextAlign.Center
                        TableColumnAlign.RIGHT -> TextAlign.End
                        else -> TextAlign.Start
                    }
                    Text(
                        text = buildInlineAnnotatedString(cellInlines, colors, callbacks),
                        fontSize = (13.5f * scale).sp,
                        lineHeight = (20f * scale).sp,
                        color = colors.textSecondary,
                        textAlign = align,
                        modifier = Modifier
                            .widthIn(min = 104.dp, max = 260.dp)
                            .padding(horizontal = 12.dp),
                    )
                }
            }
        }
    }
}

/**
 * 独立图片块卡片，支持点击拉起全屏双指缩放预览。
 */
@Composable
private fun ImageBlockCard(
    image: MarkdownBlock.ImageBlock,
    callbacks: MarkdownCallbacks,
) {
    val colors = ZhiGeTheme.colors
    val resolvedUrl = remember(image.url) { NetworkFactory.resolveAssetUrl(image.url) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AsyncImage(
            model = resolvedUrl,
            contentDescription = image.alt.ifBlank { "文章配图" },
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.bgSubtle)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                .clickable { callbacks.onImageClick(resolvedUrl, image.alt) },
        )
        if (image.alt.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = image.alt,
                fontSize = 12.sp,
                color = colors.textMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * 历史遗留 `<video>` 原生跳转播放卡片。
 */
@Composable
private fun VideoLinkCard(
    rawUrl: String,
    callbacks: MarkdownCallbacks,
) {
    val colors = ZhiGeTheme.colors
    val resolved = remember(rawUrl) { NetworkFactory.resolveAssetUrl(rawUrl) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.bgSubtle)
            .border(1.dp, colors.borderDefault, RoundedCornerShape(12.dp))
            .clickable { callbacks.onExternalLinkClick(resolved) }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.PlayCircle,
            contentDescription = "播放视频",
            tint = colors.accent,
            modifier = Modifier.size(34.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "内嵌视频资源",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
            )
            Text(
                text = resolved,
                fontSize = 12.sp,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * `::: cardList` 普通卡片列表视图。
 */
@Composable
private fun CardListGrid(
    items: List<CardListItem>,
    callbacks: MarkdownCallbacks,
) {
    val colors = ZhiGeTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach { item ->
            val cardBg = parseHexColor(item.bgColor) ?: colors.bgSubtle
            val cardText = parseHexColor(item.textColor) ?: colors.textPrimary
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(cardBg)
                    .border(1.dp, colors.borderDefault, RoundedCornerShape(12.dp))
                    .clickable(enabled = item.link.isNotBlank()) {
                        dispatchMarkdownLink(item.link, callbacks)
                    }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (item.avatar.isNotBlank()) {
                    AsyncImage(
                        model = NetworkFactory.resolveAssetUrl(item.avatar),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(colors.bgMuted),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = cardText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.desc.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = item.desc,
                            fontSize = 13.sp,
                            color = cardText.copy(alpha = 0.78f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * `::: cardImgList` 16:9 封面图文卡片列表视图。
 */
@Composable
private fun CardImgListGrid(
    items: List<CardImgListItem>,
    callbacks: MarkdownCallbacks,
) {
    val colors = ZhiGeTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach { item ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.bgSubtle)
                    .border(1.dp, colors.borderDefault, RoundedCornerShape(12.dp))
                    .clickable(enabled = item.link.isNotBlank()) {
                        dispatchMarkdownLink(item.link, callbacks)
                    },
            ) {
                if (item.img.isNotBlank()) {
                    AsyncImage(
                        model = NetworkFactory.resolveAssetUrl(item.img),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .background(colors.bgMuted),
                    )
                }
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = item.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.desc.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = item.desc,
                            fontSize = 13.sp,
                            color = colors.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (item.author.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (item.avatar.isNotBlank()) {
                                AsyncImage(
                                    model = NetworkFactory.resolveAssetUrl(item.avatar),
                                    contentDescription = item.author,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape),
                                )
                            }
                            Text(
                                text = item.author,
                                fontSize = 12.sp,
                                color = colors.textMuted,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 将行内 AST 列表构建为带样式与可点击链接注解的 Compose [AnnotatedString]。
 *
 * @param inlines   行内节点列表
 * @param colors    当前知阁语义调色板
 * @param callbacks 链接与图片交互回调
 * @return 可直接传入 `Text(...)` 的富文本对象
 */
fun buildInlineAnnotatedString(
    inlines: List<InlineNode>,
    colors: ZhiGeColors,
    callbacks: MarkdownCallbacks,
): AnnotatedString = buildAnnotatedString {
    appendInlineNodes(inlines, colors, callbacks)
}

/**
 * 递归向 [AnnotatedString.Builder] 写入行内样式节点。
 */
private fun AnnotatedString.Builder.appendInlineNodes(
    nodes: List<InlineNode>,
    colors: ZhiGeColors,
    callbacks: MarkdownCallbacks,
) {
    for (node in nodes) {
        when (node) {
            is InlineNode.Text -> append(node.text)
            InlineNode.LineBreak -> append('\n')
            is InlineNode.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                appendInlineNodes(node.children, colors, callbacks)
            }
            is InlineNode.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                appendInlineNodes(node.children, colors, callbacks)
            }
            is InlineNode.Strikethrough -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                appendInlineNodes(node.children, colors, callbacks)
            }
            is InlineNode.Code -> withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    color = colors.inlineCodeText,
                    background = colors.inlineCodeBg,
                ),
            ) {
                append(" ${node.code} ")
            }
            is InlineNode.InlineMath -> withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    color = colors.accent,
                    background = colors.accentSoft,
                ),
            ) {
                append(" ${formatReadableInlineLatex(node.latex)} ")
            }
            is InlineNode.Highlight -> withStyle(
                SpanStyle(
                    background = colors.warn.copy(alpha = if (colors.isDark) 0.28f else 0.25f),
                    color = colors.textPrimary,
                ),
            ) {
                appendInlineNodes(node.children, colors, callbacks)
            }
            is InlineNode.Colored -> {
                val parsedColor = parseHexColor(node.colorValue)
                    ?: resolveCalloutColor(node.colorValue, colors.isDark)
                    ?: colors.accent
                withStyle(SpanStyle(color = parsedColor)) {
                    appendInlineNodes(node.children, colors, callbacks)
                }
            }
            is InlineNode.Link -> {
                val linkAnnotation = LinkAnnotation.Clickable(
                    tag = node.url,
                    styles = TextLinkStyles(
                        style = SpanStyle(
                            color = colors.accent,
                            textDecoration = TextDecoration.Underline,
                        ),
                    ),
                    linkInteractionListener = {
                        dispatchMarkdownLink(node.url, callbacks)
                    },
                )
                withLink(linkAnnotation) {
                    appendInlineNodes(node.children, colors, callbacks)
                }
            }
            is InlineNode.InlineImage -> {
                val resolved = NetworkFactory.resolveAssetUrl(node.url)
                val imgLink = LinkAnnotation.Clickable(
                    tag = resolved,
                    styles = TextLinkStyles(
                        style = SpanStyle(
                            color = colors.accent,
                            fontWeight = FontWeight.Medium,
                        ),
                    ),
                    linkInteractionListener = {
                        callbacks.onImageClick(resolved, node.alt)
                    },
                )
                withLink(imgLink) {
                    append("[图片: ${node.alt.ifBlank { "点击查看" }}]")
                }
            }
        }
    }
}

/**
 * 统一分发 Markdown 链接点击：自动识别站内 `/notes/{slug}` 与 `/pages/{id}` 链接并在 App 内跳转。
 *
 * @param rawUrl    原始链接地址
 * @param callbacks 交互回调
 */
fun dispatchMarkdownLink(rawUrl: String, callbacks: MarkdownCallbacks) {
    val trimmed = rawUrl.trim()
    val noteMatch = Regex("""(?:https?://[^/]+)?/(?:notes|pages)/([^/?#]+)/?(?:#([^?]+))?""").matchEntire(trimmed)
    if (noteMatch != null) {
        val slug = noteMatch.groupValues[1]
        val headingId = noteMatch.groupValues[2].takeIf { it.isNotBlank() }
        callbacks.onInternalNoteClick(slug, headingId)
    } else if (trimmed.isNotBlank()) {
        callbacks.onExternalLinkClick(NetworkFactory.resolveAssetUrl(trimmed))
    }
}

/**
 * 将常见行内 LaTeX 符号友好转换为易读 Unicode 表达式，确保在段落文字流中无需嵌入重型 WebView 也能清晰排版。
 *
 * @param latex 原始行内 LaTeX 字符串
 * @return 可读数学文本
 */
private fun formatReadableInlineLatex(latex: String): String {
    return latex
        .replace("\\alpha", "α")
        .replace("\\beta", "β")
        .replace("\\gamma", "γ")
        .replace("\\delta", "δ")
        .replace("\\lambda", "λ")
        .replace("\\mu", "μ")
        .replace("\\pi", "π")
        .replace("\\sigma", "σ")
        .replace("\\theta", "θ")
        .replace("\\omega", "ω")
        .replace("\\infty", "∞")
        .replace("\\sum", "∑")
        .replace("\\prod", "∏")
        .replace("\\int", "∫")
        .replace("\\le", "≤")
        .replace("\\leq", "≤")
        .replace("\\ge", "≥")
        .replace("\\geq", "≥")
        .replace("\\ne", "≠")
        .replace("\\neq", "≠")
        .replace("\\approx", "≈")
        .replace("\\times", "×")
        .replace("\\cdot", "·")
        .replace("\\pm", "±")
        .replace("\\to", "→")
        .replace("\\rightarrow", "→")
        .replace("\\Rightarrow", "⇒")
        .replace("\\in", "∈")
        .replace("\\subset", "⊂")
        .replace("\\sqrt", "√")
        .trim()
}

/**
 * 将知阁 20 种内置 Callout 图标名映射为对应的 Material Rounded 矢量图标。
 *
 * @param name 图标名称（小写）
 * @return 对应 [ImageVector]；若为 Emoji 或未知名称则返回 `null`
 */
private fun mapCalloutIcon(name: String): ImageVector? = when (name.lowercase()) {
    "flag" -> Icons.Rounded.Flag
    "warn" -> Icons.Rounded.Warning
    "info" -> Icons.Rounded.Info
    "check" -> Icons.Rounded.CheckCircle
    "star" -> Icons.Rounded.Star
    "pin" -> Icons.Rounded.PushPin
    "fire" -> Icons.Rounded.LocalFireDepartment
    "bulb" -> Icons.Rounded.Lightbulb
    "note" -> Icons.Rounded.Description
    "question" -> Icons.AutoMirrored.Rounded.Help
    "heart" -> Icons.Rounded.Favorite
    "zap" -> Icons.Rounded.ElectricBolt
    "bell" -> Icons.Rounded.Notifications
    "book" -> Icons.AutoMirrored.Rounded.MenuBook
    "code" -> Icons.Rounded.Code
    "clock" -> Icons.Rounded.Schedule
    "link" -> Icons.Rounded.Link
    "bookmark" -> Icons.Rounded.Bookmark
    "shield" -> Icons.Rounded.Security
    "x" -> Icons.Rounded.Close
    else -> null
}
