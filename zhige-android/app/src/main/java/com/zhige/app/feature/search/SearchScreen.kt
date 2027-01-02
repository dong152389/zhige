package com.zhige.app.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhige.app.core.network.SearchHitVo
import com.zhige.app.ui.components.ZhiGeLoadingState
import com.zhige.app.ui.components.ZhiGeStatusPlaceholder
import com.zhige.app.ui.components.formatShortDate
import com.zhige.app.ui.theme.ZhiGeTheme
import org.koin.androidx.compose.koinViewModel

/**
 * 全文搜索页面（支持 300ms 防抖在线检索、最近搜索历史、纯原生关键词 Span 高亮与断网离线搜索降级）。
 *
 * @param onBack     返回回调
 * @param onOpenNote 点击命中文章回调
 * @param viewModel  搜索 ViewModel
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenNote: (slug: String) -> Unit,
    viewModel: SearchViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val colors = ZhiGeTheme.colors
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgPage)
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // 顶部搜索输入栏（背景自然延伸至状态栏下方）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.bgCanvas)
                .statusBarsPadding()
                .padding(start = 6.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = colors.textPrimary,
                )
            }
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                placeholder = { Text("搜索笔记标题、正文或关键词…", fontSize = 14.sp) },
                singleLine = true,
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清空搜索词",
                                tint = colors.textMuted,
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.submitSearch() }),
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.borderDefault,
                    focusedContainerColor = colors.bgSubtle,
                    unfocusedContainerColor = colors.bgSubtle,
                ),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
            )
        }

        // 离线降级提示条
        if (state.isOffline && state.hasSearched) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.warn.copy(alpha = 0.14f))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = colors.warn,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "当前为离线模式，仅在本地已缓存文章中检索结果",
                    fontSize = 12.5.sp,
                    color = colors.warn,
                )
            }
        }

        when {
            !state.hasSearched && state.query.isBlank() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.history.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "最近搜索",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                            )
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = viewModel::clearHistory)
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "清空搜索历史",
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text("清空", fontSize = 12.sp, color = colors.textMuted)
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.history.forEach { keyword ->
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(colors.bgCanvas)
                                        .border(1.dp, colors.borderDefault, RoundedCornerShape(16.dp))
                                        .clickable { viewModel.selectHistory(keyword) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = colors.textFaint,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = keyword,
                                        fontSize = 13.sp,
                                        color = colors.textSecondary,
                                    )
                                }
                            }
                        }
                    } else {
                        ZhiGeStatusPlaceholder(
                            title = "输入关键词检索全站笔记",
                            subtitle = "联网时走服务端全文检索引擎，断网时自动降级检索已缓存文章",
                        )
                    }
                }
            }
            state.searching -> {
                ZhiGeLoadingState(label = "正在检索知识库…")
            }
            state.hits.isEmpty() -> {
                ZhiGeStatusPlaceholder(
                    title = "未找到相关文章",
                    subtitle = "换个关键词试试，或检查拼写",
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "count") {
                        Text(
                            text = "找到 ${state.total} 篇相关文章",
                            fontSize = 12.5.sp,
                            color = colors.textMuted,
                        )
                    }
                    itemsIndexed(
                        items = state.hits,
                        key = { idx, hit -> "${idx}_${hit.docId.ifBlank { hit.slug }}" },
                    ) { _, hit ->
                        SearchHitCard(
                            hit = hit,
                            query = state.query.trim(),
                            highlightColor = colors.accent,
                            highlightBg = colors.accentSoft,
                            onClick = {
                                viewModel.recordCurrentQueryHistory()
                                onOpenNote(hit.slug)
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 单条搜索命中结果卡片，使用纯原生 [AnnotatedString] 高亮关键词（杜绝 HTML/XSS 风险）。
 */
@Composable
private fun SearchHitCard(
    hit: SearchHitVo,
    query: String,
    highlightColor: Color,
    highlightBg: Color,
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
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (hit.visibility.equals("PRIVATE", ignoreCase = true)) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "私密文章",
                    tint = colors.warn,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = buildHighlightedText(hit.title, query, highlightColor, highlightBg),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (hit.snippet.isNotBlank()) {
            // 清除服务端可能附带的 <em> 标记后由客户端原生 Span 安全高亮
            val cleanSnippet = hit.snippet.replace(Regex("(?i)</?em>"), "")
            Text(
                text = buildHighlightedText(cleanSnippet, query, highlightColor, highlightBg),
                fontSize = 13.sp,
                lineHeight = 20.sp,
                color = colors.textSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val date = formatShortDate(hit.updatedAt)
        if (date.isNotBlank()) {
            Text(text = "更新于 $date", fontSize = 11.5.sp, color = colors.textMuted)
        }
    }
}

/**
 * 构建纯原生关键词高亮 [AnnotatedString]，支持多关键词空格拆分且忽略大小写。
 *
 * @param source         原始纯文本
 * @param query          用户输入查询串
 * @param highlightColor 高亮前景色
 * @param highlightBg    高亮背景色
 * @return 带高亮样式的 [AnnotatedString]
 */
fun buildHighlightedText(
    source: String,
    query: String,
    highlightColor: Color,
    highlightBg: Color,
): AnnotatedString {
    val terms = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (terms.isEmpty() || source.isEmpty()) return AnnotatedString(source)

    val lowerSource = source.lowercase()
    val marks = BooleanArray(source.length)
    for (term in terms) {
        val lowerTerm = term.lowercase()
        var start = lowerSource.indexOf(lowerTerm)
        while (start >= 0) {
            for (i in start until (start + lowerTerm.length).coerceAtMost(source.length)) {
                marks[i] = true
            }
            start = lowerSource.indexOf(lowerTerm, start + lowerTerm.length)
        }
    }

    return buildAnnotatedString {
        var i = 0
        while (i < source.length) {
            val marked = marks[i]
            var j = i + 1
            while (j < source.length && marks[j] == marked) j++
            val slice = source.substring(i, j)
            if (marked) {
                withStyle(
                    SpanStyle(
                        color = highlightColor,
                        background = highlightBg,
                        fontWeight = FontWeight.SemiBold,
                    ),
                ) {
                    append(slice)
                }
            } else {
                append(slice)
            }
            i = j
        }
    }
}
