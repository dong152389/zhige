package com.zhige.app.feature.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zhige.app.core.log.ZhiGeLog
import com.zhige.app.core.network.AiChatStreamRequest
import com.zhige.app.core.network.AiCitationVo
import com.zhige.app.core.network.AiMessageVo
import com.zhige.app.core.network.AiPortalMetaVo
import com.zhige.app.core.network.AiSessionVo
import com.zhige.app.core.network.AiSseEvent
import com.zhige.app.core.network.AiToolStepVo
import com.zhige.app.core.network.UpdateAiSessionRequest
import com.zhige.app.data.repository.AiRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * AI 问答流式状态机归约器（纯函数逻辑，便于 JVM 单元测试直接验证 7 类 SSE 事件聚合）。
 */
object AiStreamReducer {

    /**
     * 将单条 [AiSseEvent] 归约至当前流式助手消息快照，返回更新后的消息副本。
     *
     * @param current 当前正在流式构建的助手消息
     * @param event   新到达的 SSE 事件
     * @return 更新后的助手消息
     */
    fun applyEvent(current: AiMessageVo, event: AiSseEvent): AiMessageVo {
        return when (event) {
            is AiSseEvent.Session -> current.copy(sessionId = event.session.id)
            is AiSseEvent.Step -> {
                val updatedSteps = upsertStep(current.toolSteps, event.step)
                current.copy(toolSteps = updatedSteps)
            }
            is AiSseEvent.Reasoning -> {
                val nextReasoning = (current.reasoningContent.orEmpty()) + event.delta
                current.copy(reasoningContent = nextReasoning)
            }
            is AiSseEvent.Delta -> {
                current.copy(content = current.content + event.delta)
            }
            is AiSseEvent.Citations -> {
                current.copy(citations = event.citations)
            }
            is AiSseEvent.Done -> {
                current.copy(
                    id = event.summary.assistantMessageId.ifBlank { current.id },
                    sessionId = event.summary.sessionId.ifBlank { current.sessionId },
                    modelName = event.summary.modelName.ifBlank { current.modelName },
                    promptTokens = event.summary.promptTokens,
                    completionTokens = event.summary.completionTokens,
                    totalTokens = event.summary.totalTokens,
                    status = event.summary.status,
                )
            }
            is AiSseEvent.Error -> {
                val errSuffix = if (current.content.isBlank()) event.message else "${current.content}\n\n> ${event.message}"
                current.copy(content = errSuffix, status = "FAILED")
            }
        }
    }

    /**
     * 按 `stepId` 更新或追加 Agent 工具步骤状态（先 `RUNNING` 后 `DONE`/`ERROR`）。
     */
    private fun upsertStep(list: List<AiToolStepVo>, step: AiToolStepVo): List<AiToolStepVo> {
        val idx = list.indexOfFirst { it.stepId == step.stepId }
        return if (idx >= 0) {
            list.toMutableList().apply { this[idx] = step }
        } else {
            list + step
        }
    }
}

/**
 * 当前文章上下文绑定信息（用于从阅读页点击「问本文」切入 `DOC` 模式）。
 */
data class AiDocContext(
    val docId: String,
    val docSlug: String,
    val docTitle: String,
)

/**
 * AI 知识库问答页面 UI 状态模型。
 */
data class AiUiState(
    val loading: Boolean = true,
    val offlineMode: Boolean = false,
    val meta: AiPortalMetaVo? = null,
    val sessions: List<AiSessionVo> = emptyList(),
    val activeSessionId: String? = null,
    val messages: List<AiMessageVo> = emptyList(),
    val scopeType: String = "ALL",
    val docContext: AiDocContext? = null,
    val selectedModelId: String? = null,
    val strictKbOnly: Boolean = false,
    val inputText: String = "",
    val streaming: Boolean = false,
    val error: String? = null,
)

/**
 * AI 知识库问答 ViewModel（支持全库/当前文章双模式、历史会话管理、模型与知识库开关、
 * SSE 流式渲染与中断/重新生成以及断网离线回看历史对话）。
 *
 * @property aiRepository AI 数据仓库
 */
class AiViewModel(
    private val aiRepository: AiRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AiUiState())

    /** 对外暴露的只读 AI 问答状态流。 */
    val uiState: StateFlow<AiUiState> = _uiState.asStateFlow()

    private var streamJob: Job? = null

    init {
        initialize()
    }

    /**
     * 先加载本地 Room 离线缓存，再拉取远端 AI 元数据与历史会话列表。
     */
    fun initialize() {
        viewModelScope.launch {
            val cachedMeta = aiRepository.readCachedMeta()
            val cachedSessions = aiRepository.readCachedSessions()
            if (cachedMeta != null || cachedSessions.isNotEmpty()) {
                val firstSession = cachedSessions.firstOrNull()
                val cachedMsgs = firstSession?.let { aiRepository.readCachedMessages(it.id) }.orEmpty()
                _uiState.update {
                    it.copy(
                        loading = false,
                        meta = cachedMeta,
                        sessions = cachedSessions,
                        activeSessionId = it.activeSessionId ?: firstSession?.id,
                        messages = if (it.messages.isEmpty()) cachedMsgs else it.messages,
                        selectedModelId = it.selectedModelId ?: cachedMeta?.defaultChatModelId,
                    )
                }
            }
            refreshRemote()
        }
    }

    /**
     * 刷新远端 AI 元数据与历史会话列表。
     */
    fun refreshRemote() {
        viewModelScope.launch {
            val metaRes = runCatching { aiRepository.refreshMeta() }
            val sessionsRes = runCatching { aiRepository.refreshSessions() }

            if (metaRes.isSuccess) {
                val meta = metaRes.getOrThrow()
                val sessions = sessionsRes.getOrElse { _uiState.value.sessions }
                _uiState.update { prev ->
                    val resolvedModel = prev.selectedModelId
                        ?.takeIf { id -> meta.chatModels.any { it.id == id } }
                        ?: meta.defaultChatModelId
                        ?: meta.chatModels.firstOrNull()?.id
                    prev.copy(
                        loading = false,
                        offlineMode = false,
                        meta = meta,
                        sessions = sessions,
                        selectedModelId = resolvedModel,
                        error = null,
                    )
                }
            } else {
                ZhiGeLog.w(TAG, "刷新 AI 服务状态失败，已进入离线回看模式：${metaRes.exceptionOrNull()?.message}")
                _uiState.update { prev ->
                    prev.copy(
                        loading = false,
                        offlineMode = true,
                        error = if (prev.sessions.isEmpty() && prev.meta == null) {
                            "当前处于离线状态，联网后可使用 AI 知识库问答"
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    /**
     * 从文章阅读页进入「问本文」模式：绑定指定文档上下文并开启或切换到对应新对话。
     *
     * @param docId    文档 ID
     * @param docSlug  文档 Slug
     * @param docTitle 文档标题
     */
    fun bindDocumentScope(docId: String, docSlug: String, docTitle: String) {
        stopStreaming()
        _uiState.update {
            it.copy(
                scopeType = "DOC",
                docContext = AiDocContext(docId = docId, docSlug = docSlug, docTitle = docTitle),
                activeSessionId = null,
                messages = emptyList(),
                error = null,
            )
        }
    }

    /**
     * 切换问答范围（`ALL` 全库模式 / `DOC` 当前文章模式）。
     *
     * @param scopeType 目标范围标识
     */
    fun switchScope(scopeType: String) {
        if (scopeType == "DOC" && _uiState.value.docContext == null) return
        stopStreaming()
        _uiState.update {
            it.copy(
                scopeType = scopeType,
                activeSessionId = null,
                messages = emptyList(),
                error = null,
            )
        }
    }

    /**
     * 开启一条全新空白会话（保留当前范围与模型配置）。
     */
    fun startNewSession() {
        stopStreaming()
        _uiState.update {
            it.copy(
                activeSessionId = null,
                messages = emptyList(),
                error = null,
            )
        }
    }

    /**
     * 切换到指定历史会话并加载历史消息（离线时读取本地 Room 缓存只读展示）。
     *
     * @param session 目标历史会话
     */
    fun selectSession(session: AiSessionVo) {
        stopStreaming()
        viewModelScope.launch {
            val cachedMsgs = aiRepository.readCachedMessages(session.id).orEmpty()
            val boundDoc = if (session.scopeType == "DOC" && !session.docId.isNullOrBlank()) {
                AiDocContext(
                    docId = session.docId,
                    docSlug = session.docSlug.orEmpty(),
                    docTitle = session.docTitle.orEmpty().ifBlank { "当前文章" },
                )
            } else {
                _uiState.value.docContext
            }
            _uiState.update {
                it.copy(
                    activeSessionId = session.id,
                    scopeType = session.scopeType,
                    docContext = boundDoc,
                    selectedModelId = session.modelConfigId ?: it.selectedModelId,
                    strictKbOnly = session.strictKbOnly,
                    messages = cachedMsgs,
                    error = null,
                )
            }

            runCatching { aiRepository.refreshMessages(session.id) }
                .onSuccess { fresh ->
                    _uiState.update { prev ->
                        if (prev.activeSessionId == session.id) {
                            prev.copy(messages = fresh, offlineMode = false)
                        } else {
                            prev
                        }
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(offlineMode = true) }
                }
        }
    }

    /**
     * 重命名指定历史会话。
     *
     * @param sessionId 会话 ID
     * @param newTitle  新标题
     */
    fun renameSession(sessionId: String, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                aiRepository.updateSession(sessionId, UpdateAiSessionRequest(title = trimmed))
            }.onSuccess { updated ->
                _uiState.update { prev ->
                    prev.copy(
                        sessions = prev.sessions.map { if (it.id == updated.id) updated else it },
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "重命名会话失败") }
            }
        }
    }

    /**
     * 删除指定历史会话；若删除的是当前会话则同步重置空白状态。
     *
     * @param sessionId 会话 ID
     */
    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            runCatching { aiRepository.deleteSession(sessionId) }
                .onSuccess {
                    _uiState.update { prev ->
                        val remaining = prev.sessions.filterNot { it.id == sessionId }
                        val resetActive = prev.activeSessionId == sessionId
                        prev.copy(
                            sessions = remaining,
                            activeSessionId = if (resetActive) null else prev.activeSessionId,
                            messages = if (resetActive) emptyList() else prev.messages,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "删除会话失败") }
                }
        }
    }

    /**
     * 切换当前使用的 Chat 模型（若已有活跃会话则同步更新服务端会话偏好）。
     *
     * @param modelId 模型配置 ID
     */
    fun selectModel(modelId: String) {
        _uiState.update { it.copy(selectedModelId = modelId) }
        val activeId = _uiState.value.activeSessionId ?: return
        viewModelScope.launch {
            runCatching {
                aiRepository.updateSession(activeId, UpdateAiSessionRequest(modelConfigId = modelId))
            }
        }
    }

    /**
     * 切换「仅基于知识库回答」严格开关。
     *
     * @param enabled 是否开启严格知识库模式
     */
    fun setStrictKbOnly(enabled: Boolean) {
        _uiState.update { it.copy(strictKbOnly = enabled) }
        val activeId = _uiState.value.activeSessionId ?: return
        viewModelScope.launch {
            runCatching {
                aiRepository.updateSession(activeId, UpdateAiSessionRequest(strictKbOnly = enabled))
            }
        }
    }

    /**
     * 更新底部输入框内容。
     *
     * @param text 输入文本
     */
    fun onInputChange(text: String) {
        _uiState.update { it.copy(inputText = text, error = null) }
    }

    /**
     * 发送用户提问并启动 SSE 流式问答。
     */
    fun sendMessage() {
        val state = _uiState.value
        val prompt = state.inputText.trim()
        if (prompt.isEmpty() || state.streaming || state.offlineMode) return

        _uiState.update { it.copy(inputText = "", error = null) }
        launchStream(
            prompt = prompt,
            regenerateMessageId = null,
            appendUserBubble = true,
        )
    }

    /**
     * 重新生成指定助手回答消息。
     *
     * @param assistantMessage 待重新生成的助手消息
     */
    fun regenerate(assistantMessage: AiMessageVo) {
        val state = _uiState.value
        if (state.streaming || state.offlineMode) return
        val idx = state.messages.indexOfFirst { it.id == assistantMessage.id }
        val userPrompt = state.messages
            .take(if (idx >= 0) idx else state.messages.size)
            .lastOrNull { it.role.equals("USER", ignoreCase = true) }
            ?.content
            ?.trim()
            .orEmpty()
        if (userPrompt.isEmpty()) return

        // 移除旧的待替换助手消息
        _uiState.update { prev ->
            prev.copy(messages = prev.messages.filterNot { it.id == assistantMessage.id })
        }
        launchStream(
            prompt = userPrompt,
            regenerateMessageId = assistantMessage.id.takeUnless { it.startsWith("local_") },
            appendUserBubble = false,
        )
    }

    /**
     * 主动中断正在进行的 SSE 流式生成。
     */
    fun stopStreaming() {
        if (streamJob?.isActive == true) {
            streamJob?.cancel()
            _uiState.update { prev ->
                val updated = prev.messages.mapIndexed { idx, msg ->
                    if (idx == prev.messages.lastIndex && msg.role == "ASSISTANT" && msg.status == "STREAMING") {
                        msg.copy(status = "STOPPED")
                    } else {
                        msg
                    }
                }
                prev.copy(streaming = false, messages = updated)
            }
        }
        streamJob = null
    }

    /**
     * 发起流式问答协程并实时归约全部 SSE 事件。
     */
    private fun launchStream(
        prompt: String,
        regenerateMessageId: String?,
        appendUserBubble: Boolean,
    ) {
        val snapshot = _uiState.value
        val nowTag = System.currentTimeMillis()
        val tempUserId = "local_user_$nowTag"
        val tempAssistantId = "local_assistant_$nowTag"

        val userBubble = AiMessageVo(
            id = tempUserId,
            sessionId = snapshot.activeSessionId.orEmpty(),
            role = "USER",
            content = prompt,
            status = "COMPLETED",
        )
        val assistantPlaceholder = AiMessageVo(
            id = tempAssistantId,
            sessionId = snapshot.activeSessionId.orEmpty(),
            role = "ASSISTANT",
            content = "",
            status = "STREAMING",
        )

        _uiState.update { prev ->
            val nextMsgs = if (appendUserBubble) {
                prev.messages + userBubble + assistantPlaceholder
            } else {
                prev.messages + assistantPlaceholder
            }
            prev.copy(streaming = true, messages = nextMsgs, error = null)
        }

        val request = AiChatStreamRequest(
            sessionId = snapshot.activeSessionId,
            scopeType = snapshot.scopeType,
            docId = if (snapshot.scopeType == "DOC") snapshot.docContext?.docId else null,
            modelConfigId = snapshot.selectedModelId,
            strictKbOnly = snapshot.strictKbOnly,
            message = prompt,
            regenerateMessageId = regenerateMessageId,
        )

        streamJob = viewModelScope.launch {
            var currentAssistantId = tempAssistantId
            var currentSessionId = snapshot.activeSessionId
            try {
                aiRepository.streamChat(request).collect { event ->
                    when (event) {
                        is AiSseEvent.Session -> {
                            currentSessionId = event.session.id
                            _uiState.update { prev ->
                                val exists = prev.sessions.any { it.id == event.session.id }
                                val nextSessions = if (exists) {
                                    prev.sessions.map { if (it.id == event.session.id) event.session else it }
                                } else {
                                    listOf(event.session) + prev.sessions
                                }
                                prev.copy(
                                    activeSessionId = event.session.id,
                                    sessions = nextSessions,
                                    messages = prev.messages.map { m ->
                                        if (m.id == currentAssistantId) AiStreamReducer.applyEvent(m, event) else m
                                    },
                                )
                            }
                        }
                        is AiSseEvent.Done -> {
                            val finalAssistantId = event.summary.assistantMessageId.ifBlank { currentAssistantId }
                            currentSessionId = event.summary.sessionId.ifBlank { currentSessionId }
                            _uiState.update { prev ->
                                val updatedMsgs = prev.messages.map { m ->
                                    when (m.id) {
                                        tempUserId -> m.copy(
                                            id = event.summary.userMessageId.ifBlank { m.id },
                                            sessionId = currentSessionId.orEmpty(),
                                        )
                                        currentAssistantId -> AiStreamReducer.applyEvent(m, event)
                                        else -> m
                                    }
                                }
                                prev.copy(
                                    streaming = false,
                                    activeSessionId = currentSessionId,
                                    messages = updatedMsgs,
                                )
                            }
                            currentAssistantId = finalAssistantId
                            currentSessionId?.let { sid ->
                                aiRepository.cacheMessages(sid, _uiState.value.messages)
                            }
                        }
                        else -> {
                            _uiState.update { prev ->
                                val updatedMsgs = prev.messages.map { m ->
                                    if (m.id == currentAssistantId) AiStreamReducer.applyEvent(m, event) else m
                                }
                                prev.copy(
                                    messages = updatedMsgs,
                                    streaming = if (event is AiSseEvent.Error) false else prev.streaming,
                                )
                            }
                        }
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (ex: Exception) {
                ZhiGeLog.e(TAG, "AI 流式问答执行异常：${ex.message}", ex)
                _uiState.update { prev ->
                    val errMsg = ex.message ?: "流式问答连接异常"
                    prev.copy(
                        streaming = false,
                        error = errMsg,
                        messages = prev.messages.map { m ->
                            if (m.id == currentAssistantId) {
                                AiStreamReducer.applyEvent(m, AiSseEvent.Error(null, errMsg))
                            } else {
                                m
                            }
                        },
                    )
                }
            } finally {
                _uiState.update { it.copy(streaming = false) }
            }
        }
    }

    companion object {
        private const val TAG = "知阁AI问答VM"
    }
}
