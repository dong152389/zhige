package com.zhige.app.core.network

import com.zhige.app.core.log.ZhiGeLog
import com.zhige.app.core.security.TokenRefreshCoordinator
import com.zhige.app.core.security.TokenStorage
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * AI SSE 流式事件密封类型，严格对应后端 `AiPortalController` 推送的 7 种事件。
 */
sealed interface AiSseEvent {
    /** 会话创建或绑定事件（`event: session`）。 */
    data class Session(val session: AiSessionVo) : AiSseEvent

    /** ReAct Agent 工具检索/阅读步骤事件（`event: step`）。 */
    data class Step(val step: AiToolStepVo) : AiSseEvent

    /** 深度思考过程增量片段（`event: reasoning`）。 */
    data class Reasoning(val delta: String) : AiSseEvent

    /** 正式回答正文增量片段（`event: delta`）。 */
    data class Delta(val delta: String) : AiSseEvent

    /** 章节级/联网引用来源列表（`event: citations`）。 */
    data class Citations(val citations: List<AiCitationVo>) : AiSseEvent

    /** 流式生成结束汇总（`event: done`）。 */
    data class Done(val summary: AiStreamDoneVo) : AiSseEvent

    /** 服务端流式错误通知（`event: error`）。 */
    data class Error(val code: Int?, val message: String) : AiSseEvent
}

/**
 * 纯状态机形式的 SSE 行解析器，严格遵循 W3C Server-Sent Events 规范。
 *
 * 自动忽略 `:stream-open`、`:keepalive` 等注释行，支持多行 `data:` 拼接，并可在 JVM 单元测试中直接验证。
 *
 * @property json Kotlinx Serialization JSON 解析器
 */
class AiSseFrameParser(
    private val json: Json = NetworkFactory.appJson,
) {
    private var currentEvent: String? = null
    private val dataBuffer = StringBuilder()

    /**
     * 向解析器喂入一行文本，若遇到空行触发帧派发则返回解析后的 [AiSseEvent]。
     *
     * @param line 去除换行符后的单行文本
     * @return 若构成完整事件帧则返回对应 [AiSseEvent]，否则返回 `null`
     */
    fun feedLine(line: String): AiSseEvent? {
        if (line.isEmpty()) {
            return flushEvent()
        }
        if (line.startsWith(":")) {
            // 忽略 `:stream-open` 与 `:keepalive` 心跳注释行
            return null
        }
        val colonIdx = line.indexOf(':')
        val field = if (colonIdx == -1) line else line.substring(0, colonIdx)
        val rawValue = if (colonIdx == -1) "" else line.substring(colonIdx + 1)
        val value = if (rawValue.startsWith(" ")) rawValue.substring(1) else rawValue

        when (field) {
            "event" -> currentEvent = value.trim()
            "data" -> {
                if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                dataBuffer.append(value)
            }
        }
        return null
    }

    /**
     * 在流结束时刷新缓冲区中可能遗留的最后一帧。
     *
     * @return 遗留帧事件或 `null`
     */
    fun finish(): AiSseEvent? = flushEvent()

    /**
     * 将当前累计的 event 名称与 data JSON 解码为强类型 [AiSseEvent]。
     *
     * @return 解析成功的事件，或忽略无效帧返回 `null`
     */
    private fun flushEvent(): AiSseEvent? {
        val eventName = currentEvent
        val data = dataBuffer.toString().trim()
        currentEvent = null
        dataBuffer.clear()
        if (data.isEmpty()) return null

        return try {
            when (eventName ?: "message") {
                "session" -> AiSseEvent.Session(json.decodeFromString<AiSessionVo>(data))
                "step" -> AiSseEvent.Step(json.decodeFromString<AiToolStepVo>(data))
                "reasoning" -> AiSseEvent.Reasoning(json.decodeFromString<AiStreamDeltaVo>(data).delta)
                "delta" -> AiSseEvent.Delta(json.decodeFromString<AiStreamDeltaVo>(data).delta)
                "citations" -> AiSseEvent.Citations(json.decodeFromString<List<AiCitationVo>>(data))
                "done" -> AiSseEvent.Done(json.decodeFromString<AiStreamDoneVo>(data))
                "error" -> {
                    val err = json.decodeFromString<AiStreamErrorVo>(data)
                    AiSseEvent.Error(err.code, ApiException.resolveFriendlyMessage(err.code ?: 500, err.message))
                }
                else -> null
            }
        } catch (ex: Exception) {
            ZhiGeLog.w(TAG, "解析 SSE 事件 [$eventName] 失败：${ex.message}", ex)
            null
        }
    }

    companion object {
        private const val TAG = "知阁SSE解析"
    }
}

/**
 * 知阁 AI 知识库流式对话 SSE 客户端，直接对接 `POST /api/ai/chat/stream`。
 *
 * 支持 401 自动单飞刷新后重连、取消协程立即切断底层 HTTP 连接，以及非 2xx JSON 错误精准解包。
 *
 * @property baseUrl            站点根地址
 * @property sseClient          无读超时的 SSE 专用 [OkHttpClient]
 * @property tokenStorage       加密令牌存储
 * @property refreshCoordinator 401 单飞刷新协调器
 * @property json               JSON 序列化器
 */
class AiSseClient(
    private val baseUrl: String,
    private val sseClient: OkHttpClient,
    private val tokenStorage: TokenStorage,
    private val refreshCoordinator: TokenRefreshCoordinator,
    private val json: Json = NetworkFactory.appJson,
) {

    /**
     * 发起流式问答并返回冷流 [Flow]，外部取消收集即立刻中止远端生成。
     *
     * @param requestBody AI 流式对话请求参数
     * @return 持续推送 [AiSseEvent] 的响应式流
     */
    fun streamChat(requestBody: AiChatStreamRequest): Flow<AiSseEvent> = flow {
        val url = "${NetworkFactory.normalizeBaseUrl(baseUrl)}api/ai/chat/stream"
        val jsonText = json.encodeToString(requestBody)
        var accessToken = tokenStorage.readSession()?.accessToken
            ?: throw ApiException(ApiException.CODE_UNAUTHORIZED, "请先登录后再使用 AI 问答")

        var attemptedRefresh = false
        while (true) {
            val httpRequest = Request.Builder()
                .url(url)
                .post(jsonText.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .header("Authorization", "Bearer $accessToken")
                .header("Accept", "text/event-stream")
                .header("Cache-Control", "no-cache")
                .build()

            val call = sseClient.newCall(httpRequest)
            try {
                val response = call.execute()
                response.use { resp ->
                    if (resp.code == 401 && !attemptedRefresh) {
                        attemptedRefresh = true
                        ZhiGeLog.i(TAG, "AI 流式接口返回 401，尝试单飞刷新令牌后重连")
                        val refreshed = refreshCoordinator.refreshAccessTokenIfNeeded(accessToken)
                            ?: throw ApiException(ApiException.CODE_UNAUTHORIZED, "登录状态已失效，请重新登录")
                        accessToken = refreshed
                        return@use
                    }

                    if (!resp.isSuccessful) {
                        val errBody = resp.body?.string().orEmpty()
                        val parsed = runCatching {
                            json.decodeFromString<ResultEnvelope<Unit>>(errBody)
                        }.getOrNull()
                        val code = parsed?.code ?: resp.code
                        val msg = ApiException.resolveFriendlyMessage(code, parsed?.message)
                        emit(AiSseEvent.Error(code, msg))
                        return@flow
                    }

                    val source = resp.body?.source()
                        ?: throw IOException("AI 流式响应体为空")

                    val parser = AiSseFrameParser(json)
                    while (currentCoroutineContext().isActive) {
                        val line = source.readUtf8Line() ?: break
                        val event = parser.feedLine(line)
                        if (event != null) {
                            emit(event)
                        }
                    }
                    parser.finish()?.let { emit(it) }
                    return@flow
                }
            } catch (cancel: CancellationException) {
                call.cancel()
                ZhiGeLog.i(TAG, "用户已主动中断 AI 流式生成")
                throw cancel
            } catch (ex: Exception) {
                call.cancel()
                if (ex is ApiException) throw ex
                ZhiGeLog.e(TAG, "AI 流式对话连接异常：${ex.message}", ex)
                emit(AiSseEvent.Error(null, "网络连接中断：${ex.message ?: "请检查网络后重试"}"))
                return@flow
            }
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        private const val TAG = "知阁AI流式"
    }
}
