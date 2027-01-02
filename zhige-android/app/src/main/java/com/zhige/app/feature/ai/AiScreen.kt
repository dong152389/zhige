package com.zhige.app.feature.ai

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhige.app.core.network.AiCitationVo
import com.zhige.app.core.network.AiMessageVo
import com.zhige.app.core.network.AiSessionVo
import com.zhige.app.core.network.AiToolStepVo
import com.zhige.app.markdown.ui.MarkdownCallbacks
import com.zhige.app.markdown.ui.NativeMarkdownContent
import com.zhige.app.ui.components.FullscreenImagePreviewDialog
import com.zhige.app.ui.components.ZhiGeStatusPlaceholder
import com.zhige.app.ui.components.openExternalUrl
import com.zhige.app.ui.theme.ReaderFontScale
import com.zhige.app.ui.theme.ZhiGeTheme
import kotlinx.coroutines.launch

/**
 * 知阁 AI 知识库流式问答页面（支持全库/当前文章双模式、历史会话抽屉管理、模型与严格知识库开关、
 * 思考过程与 Agent 工具步骤折叠、章节级引用跳转与离线只读回看）。
 *
 * @param viewModel       全局共享 AI 状态管理 ViewModel（以便阅读页「问本文」直接注入上下文）
 * @param fontScale       阅读字号缩放倍率
 * @param onOpenNote      点击知识库章节引用卡片跳转至对应文章指定章节回调
 */
@Composable
fun AiScreen(
    viewModel: AiViewModel,
    fontScale: ReaderFontScale,
    onOpenNote: (slug: String, headingId: String?) -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val colors = ZhiGeTheme.colors
    val context = LocalContext.current
    val toolbarArgb = colors.bgCanvas.toArgb()
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val listState = rememberLazyListState()

    var showModelMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<AiSessionVo?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<AiSessionVo?>(null) }
    var previewImage by remember { mutableStateOf<Pair<String, String>?>(null) }

    // 流式输出时自动滚动到底部保持最新内容可见
    LaunchedEffect(state.messages.size, state.messages.lastOrNull()?.content?.length) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = colors.bgCanvas,
                windowInsets = WindowInsets.statusBars,
                modifier = Modifier.widthIn(max = 310.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "历史会话",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                    )
                    IconButton(
                        onClick = {
                            viewModel.startNewSession()
                            scope.launch { drawerState.close() }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "新建会话",
                            tint = colors.accent,
                        )
                    }
                }
                HorizontalDivider(color = colors.borderSubtle)
                if (state.sessions.isEmpty()) {
                    ZhiGeStatusPlaceholder(
                        title = "暂无历史会话",
                        subtitle = "发送第一条问题后将自动保存",
                        modifier = Modifier.fillMaxHeight(),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxHeight(),
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(items = state.sessions, key = { it.id }) { session ->
                            val active = session.id == state.activeSessionId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) colors.accentSoft else colors.bgSubtle)
                                    .clickable {
                                        viewModel.selectSession(session)
                                        scope.launch { drawerState.close() }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = session.title.ifBlank { "未命名对话" },
                                        fontSize = 13.5.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (active) colors.accent else colors.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (session.scopeType == "DOC") {
                                            "单篇 · ${session.docTitle.orEmpty()}"
                                        } else {
                                            "全库知识库"
                                        },
                                        fontSize = 11.sp,
                                        color = colors.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (!state.offlineMode) {
                                    IconButton(
                                        onClick = {
                                            renameTarget = session
                                            renameInput = session.title
                                        },
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = "重命名会话",
                                            tint = colors.textMuted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = { deleteTarget = session },
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "删除会话",
                                            tint = colors.err.copy(alpha = 0.8f),
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bgPage)
                .imePadding(),
        ) {
            // 1. 顶栏（历史抽屉 + 标题 + 新建会话；背景平滑衔接状态栏）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bgCanvas)
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { scope.launch { drawerState.open() } }) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "历史会话列表",
                        tint = colors.textPrimary,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI 知识库问答",
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                    )
                    val subtitle = when {
                        state.offlineMode -> "离线只读模式（可回看历史对话）"
                        state.scopeType == "DOC" && state.docContext != null ->
                            "当前文章：${state.docContext?.docTitle}"
                        else -> "全库知识库 ReAct 检索模式"
                    }
                    Text(
                        text = subtitle,
                        fontSize = 11.5.sp,
                        color = if (state.offlineMode) colors.warn else colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = viewModel::startNewSession) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "新建对话",
                        tint = colors.accent,
                    )
                }
            }

            // 2. 控制条（范围切换 + 模型下拉 + 仅基于知识库开关）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.bgCanvas)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ScopePill(
                    label = "全部知识库",
                    selected = state.scopeType == "ALL",
                    onClick = { viewModel.switchScope("ALL") },
                )
                if (state.docContext != null) {
                    ScopePill(
                        label = "本文：${state.docContext?.docTitle?.take(10)}",
                        selected = state.scopeType == "DOC",
                        onClick = { viewModel.switchScope("DOC") },
                    )
                }

                val models = state.meta?.chatModels.orEmpty()
                val currentModel = models.firstOrNull { it.id == state.selectedModelId } ?: models.firstOrNull()
                if (currentModel != null) {
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.bgSubtle)
                                .border(1.dp, colors.borderDefault, RoundedCornerShape(16.dp))
                                .clickable { showModelMenu = true }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = currentModel.name,
                                fontSize = 12.sp,
                                color = colors.textPrimary,
                            )
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = "切换模型",
                                tint = colors.textMuted,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = showModelMenu,
                            onDismissRequest = { showModelMenu = false },
                        ) {
                            models.forEach { option ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "${option.name} (${option.modelName})",
                                            fontWeight = if (option.id == currentModel.id) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (option.id == currentModel.id) colors.accent else colors.textPrimary,
                                        )
                                    },
                                    onClick = {
                                        viewModel.selectModel(option.id)
                                        showModelMenu = false
                                    },
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(start = 4.dp),
                ) {
                    Text(
                        text = "仅知识库",
                        fontSize = 12.sp,
                        color = colors.textSecondary,
                    )
                    Switch(
                        checked = state.strictKbOnly,
                        onCheckedChange = viewModel::setStrictKbOnly,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = colors.onAccent,
                            checkedTrackColor = colors.accent,
                        ),
                    )
                }
            }
            HorizontalDivider(color = colors.borderSubtle)

            // 3. 消息列表区域
            val callbacks = remember(toolbarArgb) {
                MarkdownCallbacks(
                    onImageClick = { url, alt -> previewImage = url to alt },
                    onInternalNoteClick = onOpenNote,
                    onExternalLinkClick = { url -> openExternalUrl(context, url, toolbarArgb) },
                )
            }

            if (state.messages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Text(
                            text = if (state.scopeType == "DOC") "针对当前文章提问" else "向知阁知识库提问",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = if (state.offlineMode) {
                                "当前处于离线状态，可点击左上角抽屉回看已缓存的历史问答"
                            } else {
                                "支持语义混合检索、深度推理过程展示与章节级原文引用溯源"
                            },
                            fontSize = 13.sp,
                            color = colors.textMuted,
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(items = state.messages, key = { it.id }) { msg ->
                        if (msg.role.equals("USER", ignoreCase = true)) {
                            UserMessageBubble(msg.content)
                        } else {
                            AssistantMessageCard(
                                message = msg,
                                isLast = msg.id == state.messages.lastOrNull()?.id,
                                streaming = state.streaming,
                                offline = state.offlineMode,
                                fontScale = fontScale,
                                callbacks = callbacks,
                                onRegenerate = { viewModel.regenerate(msg) },
                                onCitationClick = { citation ->
                                    if (citation.sourceType.equals("WEB", ignoreCase = true) && !citation.url.isNullOrBlank()) {
                                        openExternalUrl(context, citation.url, toolbarArgb)
                                    } else if (!citation.docSlug.isNullOrBlank()) {
                                        onOpenNote(citation.docSlug, citation.headingId?.takeIf { it.isNotBlank() })
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // 4. 底部输入与发送 / 停止栏
            HorizontalDivider(color = colors.borderSubtle)
            if (state.offlineMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.bgCanvas)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = colors.warn,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "当前离线，联网后可继续提问",
                        fontSize = 13.5.sp,
                        color = colors.textMuted,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::refreshRemote) {
                        Text("重试联网", color = colors.accent)
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.bgCanvas)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = state.inputText,
                        onValueChange = viewModel::onInputChange,
                        placeholder = { Text("输入你的问题…", fontSize = 14.sp) },
                        maxLines = 4,
                        enabled = !state.streaming,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderDefault,
                            focusedContainerColor = colors.bgSubtle,
                            unfocusedContainerColor = colors.bgSubtle,
                        ),
                        modifier = Modifier.weight(1f),
                    )

                    if (state.streaming) {
                        IconButton(
                            onClick = viewModel::stopStreaming,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(colors.err),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = "停止生成",
                                tint = colors.onAccent,
                            )
                        }
                    } else {
                        val canSend = state.inputText.isNotBlank()
                        IconButton(
                            onClick = viewModel::sendMessage,
                            enabled = canSend,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(if (canSend) colors.accent else colors.bgMuted),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "发送问题",
                                tint = if (canSend) colors.onAccent else colors.textFaint,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    // 重命名会话弹窗
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("重命名会话") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true,
                    label = { Text("会话标题") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameSession(target.id, renameInput)
                        renameTarget = null
                    },
                ) {
                    Text("保存", color = colors.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("取消")
                }
            },
        )
    }

    // 删除会话确认弹窗
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除历史会话") },
            text = { Text("确定要删除「${target.title}」及其全部对话消息吗？此操作不可撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSession(target.id)
                        deleteTarget = null
                    },
                ) {
                    Text("删除", color = colors.err)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("取消")
                }
            },
        )
    }

    previewImage?.let { (url, alt) ->
        FullscreenImagePreviewDialog(
            imageUrl = url,
            alt = alt,
            onDismiss = { previewImage = null },
        )
    }
}

/**
 * 范围切换小胶囊按钮。
 */
@Composable
private fun ScopePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = ZhiGeTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) colors.accentSoft else colors.bgSubtle)
            .border(
                1.dp,
                if (selected) colors.accent.copy(alpha = 0.45f) else colors.borderDefault,
                RoundedCornerShape(16.dp),
            )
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
 * 右对齐用户提问气泡。
 */
@Composable
private fun UserMessageBubble(text: String) {
    val colors = ZhiGeTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(RoundedCornerShape(14.dp, 4.dp, 14.dp, 14.dp))
                .background(colors.accent)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                text = text,
                fontSize = 14.5.sp,
                lineHeight = 22.sp,
                color = colors.onAccent,
            )
        }
    }
}

/**
 * AI 助手回答卡片（含工具调用步骤折叠、深度思考折叠、原生 Markdown 正文、章节级引用溯源与重新生成）。
 */
@Composable
private fun AssistantMessageCard(
    message: AiMessageVo,
    isLast: Boolean,
    streaming: Boolean,
    offline: Boolean,
    fontScale: ReaderFontScale,
    callbacks: MarkdownCallbacks,
    onRegenerate: () -> Unit,
    onCitationClick: (AiCitationVo) -> Unit,
) {
    val colors = ZhiGeTheme.colors
    var stepsExpanded by remember(message.id) { mutableStateOf(message.status == "STREAMING") }
    var reasoningExpanded by remember(message.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.bgCanvas)
            .border(1.dp, colors.borderDefault, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // 1. Agent 工具检索步骤折叠卡片
        if (message.toolSteps.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.bgSubtle)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { stepsExpanded = !stepsExpanded },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "知识库检索步骤（${message.toolSteps.size}）",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textSecondary,
                    )
                    Icon(
                        imageVector = if (stepsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
                AnimatedVisibility(visible = stepsExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        message.toolSteps.forEach { step ->
                            ToolStepRow(step)
                        }
                    }
                }
            }
        }

        // 2. 深度思考过程折叠卡片
        if (!message.reasoningContent.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.bgSubtle)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { reasoningExpanded = !reasoningExpanded },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Psychology,
                            contentDescription = null,
                            tint = colors.calloutNote,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "深度思考过程",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.calloutNote,
                        )
                    }
                    Icon(
                        imageVector = if (reasoningExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }
                AnimatedVisibility(visible = reasoningExpanded) {
                    Text(
                        text = message.reasoningContent.orEmpty(),
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        color = colors.textSecondary,
                    )
                }
            }
        }

        // 3. 正文 Markdown 渲染或生成中占位
        if (message.content.isBlank() && message.status == "STREAMING") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(
                    color = colors.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp),
                )
                Text("正在检索知识库并组织回答…", fontSize = 13.sp, color = colors.textMuted)
            }
        } else if (message.content.isNotBlank()) {
            NativeMarkdownContent(
                markdown = message.content,
                fontScale = fontScale,
                callbacks = callbacks,
            )
        }

        // 4. 章节级引用来源卡片
        if (message.citations.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "参考来源（${message.citations.size}）",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textMuted,
                )
                message.citations.forEach { citation ->
                    val isWeb = citation.sourceType.equals("WEB", ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.bgSubtle)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                            .clickable { onCitationClick(citation) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (isWeb) Icons.Rounded.Language else Icons.Rounded.Description,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = citation.docTitle?.takeIf { it.isNotBlank() }
                                    ?: citation.url.orEmpty().ifBlank { "引用来源" },
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = citation.headingPath?.takeIf { it.isNotBlank() }
                                ?: citation.snippet.orEmpty()
                            if (sub.isNotBlank()) {
                                Text(
                                    text = sub,
                                    fontSize = 11.5.sp,
                                    color = colors.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. 底部元信息与重新生成按钮
        if (message.status != "STREAMING") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val metaText = buildList {
                    if (message.modelName.isNotBlank()) add(message.modelName)
                    if (message.totalTokens > 0) add("${message.totalTokens} tokens")
                    if (message.status == "STOPPED") add("已中止")
                }.joinToString(" · ")
                Text(text = metaText, fontSize = 11.sp, color = colors.textFaint)

                if (isLast && !streaming && !offline) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onRegenerate)
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "重新生成",
                            tint = colors.accent,
                            modifier = Modifier.size(14.dp),
                        )
                        Text("重新生成", fontSize = 11.5.sp, color = colors.accent)
                    }
                }
            }
        }
    }
}

/**
 * 单条 Agent 工具调用步骤行。
 */
@Composable
private fun ToolStepRow(step: AiToolStepVo) {
    val colors = ZhiGeTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (step.status.uppercase()) {
            "RUNNING" -> CircularProgressIndicator(
                color = colors.accent,
                strokeWidth = 1.8.dp,
                modifier = Modifier.size(13.dp),
            )
            "ERROR" -> Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = colors.err,
                modifier = Modifier.size(14.dp),
            )
            else -> Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = colors.ok,
                modifier = Modifier.size(14.dp),
            )
        }
        Column {
            Text(
                text = step.label.ifBlank { step.toolName },
                fontSize = 12.sp,
                color = colors.textPrimary,
            )
            if (!step.summary.isNullOrBlank()) {
                Text(
                    text = step.summary,
                    fontSize = 11.sp,
                    color = colors.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
