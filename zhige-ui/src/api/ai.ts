/**
 * 知阁 AI 知识库问答与管理后台接口客户端模块。
 * 门户 SSE 流式接口使用原生 fetch + 反爬动态签名头 + Bearer Token，并复用全局单飞 401 刷新逻辑。
 */
import { ApiError, getAccessToken, getRefreshToken, http, refreshAccessToken } from '@/api/http'
import { ErrorCode, type ApiResult, type PageResult } from '@/types/api'
import type {
  AiChannel,
  AiChannelDeleteRequest,
  AiChannelSaveRequest,
  AiChannelToggleRequest,
  AiChatStreamHandlers,
  AiChatStreamRequest,
  AiCitation,
  AiDocIndexStatus,
  AiFetchRemoteModelsRequest,
  AiIndexDocsQuery,
  AiIndexSummary,
  AiMessage,
  AiModelCatalogItem,
  AiModelCatalogLookupRequest,
  AiModelCatalogStatus,
  AiModelConfig,
  AiModelConfigSaveRequest,
  AiModelTestResult,
  AiPortalMeta,
  AiRemoteModelsFetchResult,
  AiSession,
  AiSettings,
  AiStreamDeltaPayload,
  AiStreamDonePayload,
  AiStreamErrorPayload,
  AiToolStep,
  AiUsageSummary,
  CreateAiSessionRequest,
  UpdateAiSessionRequest,
} from '@/types/ai'
import { buildAntiCrawlHeaders } from '@/utils/antiCrawl'

/** 流式问答接口的规范路径（同时用于反爬签名计算） */
const AI_CHAT_STREAM_PATH = '/api/ai/chat/stream'

// ==========================================================================
// 1. 门户接口（/api/ai/*）
// ==========================================================================

/**
 * 获取门户端 AI 功能元信息与可用对话模型列表（GET /api/ai/meta）。
 *
 * @returns AI 开关状态、向量库状态及可用对话模型下拉选项
 */
export async function getAiPortalMeta(): Promise<AiPortalMeta> {
  return http.get<AiPortalMeta>('/ai/meta')
}

/**
 * 获取当前登录用户的 AI 对话会话列表（GET /api/ai/sessions）。
 *
 * @returns 按最近活跃时间排序的历史会话数组
 */
export async function listAiSessions(): Promise<AiSession[]> {
  return http.get<AiSession[]>('/ai/sessions')
}

/**
 * 创建新的 AI 对话会话（POST /api/ai/sessions）。
 *
 * @param payload 会话作用域、关联文档、模型与仅基于知识库配置
 * @returns 新建的会话概要信息
 */
export async function createAiSession(payload: CreateAiSessionRequest): Promise<AiSession> {
  return http.post<AiSession, CreateAiSessionRequest>('/ai/sessions', payload)
}

/**
 * 更新指定 AI 对话会话的标题、模型或仅基于知识库开关（PUT /api/ai/sessions/{sessionId}）。
 *
 * @param sessionId 目标会话 ID
 * @param payload 待更新字段
 * @returns 更新后的会话概要信息
 */
export async function updateAiSession(
  sessionId: string,
  payload: UpdateAiSessionRequest,
): Promise<AiSession> {
  return http.put<AiSession, UpdateAiSessionRequest>(
    `/ai/sessions/${encodeURIComponent(sessionId)}`,
    payload,
  )
}

/**
 * 删除指定 AI 对话会话及其消息记录（DELETE /api/ai/sessions/{sessionId}）。
 *
 * @param sessionId 待删除的会话 ID
 */
export async function deleteAiSession(sessionId: string): Promise<void> {
  await http.delete<unknown>(`/ai/sessions/${encodeURIComponent(sessionId)}`)
}

/**
 * 获取指定 AI 对话会话的历史消息列表（GET /api/ai/sessions/{sessionId}/messages）。
 *
 * @param sessionId 目标会话 ID
 * @returns 按时间顺序排列的消息列表
 */
export async function listAiSessionMessages(sessionId: string): Promise<AiMessage[]> {
  return http.get<AiMessage[]>(`/ai/sessions/${encodeURIComponent(sessionId)}/messages`)
}

/**
 * 尝试从失败的 fetch 响应中解析后端标准错误信封并构造 `ApiError`。
 *
 * @param response 非 2xx 的 HTTP 响应对象
 * @returns 构造完成的业务异常实例
 */
async function parseStreamHttpError(response: Response): Promise<ApiError> {
  try {
    const text = await response.text()
    if (text) {
      const parsed = JSON.parse(text) as Partial<ApiResult<unknown>>
      if (typeof parsed === 'object' && parsed !== null) {
        return new ApiError(
          parsed.message || `请求失败（HTTP ${response.status}）`,
          typeof parsed.code === 'number' ? parsed.code : response.status,
          response.status,
          parsed.data,
        )
      }
    }
  } catch (error: unknown) {
    console.warn('解析 AI 流式接口错误响应失败：', error)
  }
  return new ApiError(
    `AI 服务请求失败（HTTP ${response.status}）`,
    response.status === 401 ? ErrorCode.UNAUTHORIZED : ErrorCode.INTERNAL_ERROR,
    response.status,
  )
}

/**
 * 将单条完整的 SSE 帧分发给对应业务事件回调。
 *
 * @param eventName SSE `event:` 字段名
 * @param rawData 拼接后的 SSE `data:` 文本
 * @param handlers 业务回调处理器集合
 */
function dispatchSseEvent(
  eventName: string,
  rawData: string,
  handlers: AiChatStreamHandlers,
): void {
  const data = rawData.trim()
  if (!data || data === '[DONE]') return

  let parsed: unknown
  try {
    parsed = JSON.parse(data)
  } catch (error: unknown) {
    console.warn(`解析 AI 流式事件 [${eventName}] 的 JSON 数据失败：`, error)
    return
  }

  switch (eventName) {
    case 'session':
      handlers.onSession?.(parsed as AiSession)
      break
    case 'step':
      handlers.onStep?.(parsed as AiToolStep)
      break
    case 'reasoning': {
      const payload = parsed as AiStreamDeltaPayload
      if (typeof payload?.delta === 'string') {
        handlers.onReasoning?.(payload.delta)
      }
      break
    }
    case 'delta': {
      const payload = parsed as AiStreamDeltaPayload
      if (typeof payload?.delta === 'string') {
        handlers.onDelta?.(payload.delta)
      }
      break
    }
    case 'citations':
      if (Array.isArray(parsed)) {
        handlers.onCitations?.(parsed as AiCitation[])
      }
      break
    case 'done':
      handlers.onDone?.(parsed as AiStreamDonePayload)
      break
    case 'error': {
      const payload = parsed as AiStreamErrorPayload
      handlers.onError?.({
        code: payload?.code,
        message: payload?.message || 'AI 生成过程中发生异常',
      })
      break
    }
    default:
      // 忽略未来扩展的未知事件类型以保持前向兼容
      break
  }
}

/**
 * 使用指定 AccessToken 与全新生成的反爬签名头发起单次 SSE fetch 请求。
 *
 * @param payload 问答流请求载荷
 * @param accessToken 当前有效的 Bearer AccessToken
 * @param signal 可选的 AbortSignal，用于中途停止生成
 * @returns 原生 fetch Response 对象
 */
async function performStreamFetch(
  payload: AiChatStreamRequest,
  accessToken: string | null,
  signal?: AbortSignal,
): Promise<Response> {
  const antiCrawlHeaders = buildAntiCrawlHeaders('POST', AI_CHAT_STREAM_PATH)
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    Accept: 'text/event-stream',
    'Cache-Control': 'no-cache',
    ...antiCrawlHeaders,
  }
  if (accessToken) {
    headers.Authorization = `Bearer ${accessToken}`
  }

  return fetch(AI_CHAT_STREAM_PATH, {
    method: 'POST',
    headers,
    body: JSON.stringify(payload),
    cache: 'no-store',
    signal,
  })
}

/**
 * 发起流式 AI 知识库问答（POST /api/ai/chat/stream）。
 * <p>
 * 强制携带反爬虫动态签名头与 Bearer Token；遇到 401 时自动调用全局单飞刷新后使用新 Nonce 重试一次；
 * 全程采用 `TextDecoder('utf-8')` 的 `stream: true` 模式解码，彻底避免多字节中文跨分片乱码。
 *
 * @param payload 问答上下文与用户提问载荷
 * @param handlers SSE 各事件回调处理器
 * @param signal 可选 AbortSignal，触发后将优雅中止流式读取
 * @throws {ApiError} 当服务端在建立流之前返回非 2xx 错误或响应体为空时抛出
 */
export async function streamAiChat(
  payload: AiChatStreamRequest,
  handlers: AiChatStreamHandlers,
  signal?: AbortSignal,
): Promise<void> {
  let response = await performStreamFetch(payload, getAccessToken(), signal)

  if (response.status === 401 && getRefreshToken()) {
    const nextToken = await refreshAccessToken()
    response = await performStreamFetch(payload, nextToken, signal)
  }

  if (!response.ok) {
    throw await parseStreamHttpError(response)
  }

  if (!response.body) {
    throw new ApiError('AI 流式响应体为空，请稍后重试', ErrorCode.INTERNAL_ERROR, response.status)
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  let currentEvent = 'message'
  let dataLines: string[] = []

  /** 提交当前缓存的 SSE 事件行并重置帧状态 */
  const flushEvent = (): void => {
    if (dataLines.length > 0) {
      dispatchSseEvent(currentEvent, dataLines.join('\n'), handlers)
    }
    currentEvent = 'message'
    dataLines = []
  }

  /**
   * 逐行解析缓冲区内的 SSE 协议文本。
   *
   * @param chunk 本次追加的 UTF-8 文本片段
   * @param isFinal 是否已到达流末尾，需冲刷残留内容
   */
  const processChunk = (chunk: string, isFinal: boolean): void => {
    buffer += chunk
    const lines = buffer.split(/\r?\n/)
    buffer = isFinal ? '' : (lines.pop() ?? '')

    for (const line of lines) {
      if (line === '') {
        flushEvent()
        continue
      }
      if (line.startsWith(':')) {
        // SSE 心跳或注释行，直接跳过
        continue
      }
      if (line.startsWith('event:')) {
        currentEvent = line.slice(6).trim() || 'message'
        continue
      }
      if (line.startsWith('data:')) {
        const value = line.slice(5)
        dataLines.push(value.startsWith(' ') ? value.slice(1) : value)
      }
    }

    if (isFinal) {
      flushEvent()
    }
  }

  try {
    while (true) {
      const { value, done } = await reader.read()
      if (done) {
        processChunk(decoder.decode(), true)
        break
      }
      if (value) {
        processChunk(decoder.decode(value, { stream: true }), false)
      }
    }
  } finally {
    reader.releaseLock()
  }
}

// ==========================================================================
// 2. 管理后台接口（/api/admin/ai/*）
// ==========================================================================

/**
 * 查询全部 AI 模型配置列表（GET /api/admin/ai/models）。
 *
 * @returns 脱敏后的模型配置数组
 */
export async function listAiModels(): Promise<AiModelConfig[]> {
  return http.get<AiModelConfig[]>('/admin/ai/models')
}

/**
 * 新增 AI 模型配置（POST /api/admin/ai/models）。
 *
 * @param payload 模型参数配置载荷
 * @returns 创建后的模型配置（密钥脱敏）
 */
export async function createAiModel(payload: AiModelConfigSaveRequest): Promise<AiModelConfig> {
  return http.post<AiModelConfig, AiModelConfigSaveRequest>('/admin/ai/models', payload)
}

/**
 * 更新指定 AI 模型配置（PUT /api/admin/ai/models/{id}）。
 *
 * @param id 模型配置 ID
 * @param payload 更新后的参数载荷（apiKey 留空表示不修改原密钥）
 * @returns 更新后的模型配置（密钥脱敏）
 */
export async function updateAiModel(
  id: string,
  payload: AiModelConfigSaveRequest,
): Promise<AiModelConfig> {
  return http.put<AiModelConfig, AiModelConfigSaveRequest>(
    `/admin/ai/models/${encodeURIComponent(id)}`,
    payload,
  )
}

/**
 * 将指定模型设为同用途默认主模型（PUT /api/admin/ai/models/{id}/default）。
 *
 * @param id 模型配置 ID
 */
export async function setDefaultAiModel(id: string): Promise<void> {
  await http.put<unknown>(`/admin/ai/models/${encodeURIComponent(id)}/default`)
}

/**
 * 删除指定 AI 模型配置（DELETE /api/admin/ai/models/{id}）。
 *
 * @param id 模型配置 ID
 */
export async function deleteAiModel(id: string): Promise<void> {
  await http.delete<unknown>(`/admin/ai/models/${encodeURIComponent(id)}`)
}

/**
 * 测试指定 AI 模型的网络连通性与凭据可用性（POST /api/admin/ai/models/{id}/test）。
 *
 * @param id 模型配置 ID
 * @returns 测试结果（状态、延迟、回复预览或 Embedding 维度）
 */
export async function testAiModel(id: string): Promise<AiModelTestResult> {
  return http.post<AiModelTestResult>(
    `/admin/ai/models/${encodeURIComponent(id)}/test`,
    undefined,
    { timeout: 60_000 },
  )
}

/**
 * 拉取上游 AI 渠道可用模型列表（POST /api/admin/ai/models/fetch-remote）。
 *
 * @param payload 接口根地址、密钥或既有模型引用 ID
 * @returns 命中端点、耗时及上游模型元数据列表
 */
export async function fetchRemoteAiModels(
  payload: AiFetchRemoteModelsRequest,
): Promise<AiRemoteModelsFetchResult> {
  return http.post<AiRemoteModelsFetchResult, AiFetchRemoteModelsRequest>(
    '/admin/ai/models/fetch-remote',
    payload,
    { timeout: 30_000 },
  )
}

/**
 * 按渠道聚合查询全部 AI 模型配置（GET /api/admin/ai/channels）。
 *
 * @returns New-API 风格的渠道聚合列表
 */
export async function listAiChannels(): Promise<AiChannel[]> {
  return http.get<AiChannel[]>('/admin/ai/channels')
}

/**
 * 原子新增或更新 AI 渠道及其挂载的全部模型配置（POST /api/admin/ai/channels/save）。
 *
 * @param payload 渠道与模型配置保存载荷
 * @returns 保存后的渠道聚合视图对象
 */
export async function saveAiChannel(payload: AiChannelSaveRequest): Promise<AiChannel> {
  return http.post<AiChannel, AiChannelSaveRequest>('/admin/ai/channels/save', payload)
}

/**
 * 批量启用或停用指定渠道下的全部模型（PUT /api/admin/ai/channels/toggle）。
 *
 * @param payload 模型 ID 集合与目标启用状态
 */
export async function toggleAiChannel(payload: AiChannelToggleRequest): Promise<void> {
  await http.put<unknown, AiChannelToggleRequest>('/admin/ai/channels/toggle', payload)
}

/**
 * 批量删除指定渠道及其挂载的全部模型配置（POST /api/admin/ai/channels/delete）。
 *
 * @param payload 渠道键与待删除模型 ID 集合
 */
export async function deleteAiChannel(payload: AiChannelDeleteRequest): Promise<void> {
  await http.post<unknown, AiChannelDeleteRequest>('/admin/ai/channels/delete', payload)
}

/**
 * 查询 Models.dev 模型元数据库本地缓存与后台同步状态（GET /api/admin/ai/catalog/status）。
 *
 * @returns 缓存收录量、同步状态与最近更新时间
 */
export async function getAiModelCatalogStatus(): Promise<AiModelCatalogStatus> {
  return http.get<AiModelCatalogStatus>('/admin/ai/catalog/status')
}

/**
 * 触发后台异步同步 Models.dev 模型元数据库（POST /api/admin/ai/catalog/sync）。
 *
 * @returns 触发后的即时同步状态（不会阻塞当前请求）
 */
export async function syncAiModelCatalog(): Promise<AiModelCatalogStatus> {
  return http.post<AiModelCatalogStatus>('/admin/ai/catalog/sync')
}

/**
 * 批量从本地模型元数据库缓存查询上下文窗口、最大输出与推理能力（POST /api/admin/ai/catalog/lookup）。
 *
 * @param payload 供应商标识与待查询模型名称列表
 * @returns 模型名到命中元数据的映射（仅包含命中的条目）
 */
export async function lookupAiModelCatalog(
  payload: AiModelCatalogLookupRequest,
): Promise<Record<string, AiModelCatalogItem>> {
  return http.post<Record<string, AiModelCatalogItem>, AiModelCatalogLookupRequest>(
    '/admin/ai/catalog/lookup',
    payload,
  )
}

/**
 * 获取知识库向量索引全局统计概览（GET /api/admin/ai/index/summary）。
 *
 * @returns 向量库连接状态、索引进度与当前 Embedding 维度汇总
 */
export async function getAiIndexSummary(): Promise<AiIndexSummary> {
  return http.get<AiIndexSummary>('/admin/ai/index/summary')
}

/**
 * 分页查询发布文档的向量索引状态列表（GET /api/admin/ai/index/docs）。
 *
 * @param query 分页、状态筛选与关键词查询参数
 * @returns 文档索引状态分页结果
 */
export async function listAiIndexDocs(
  query: AiIndexDocsQuery,
): Promise<PageResult<AiDocIndexStatus>> {
  return http.get<PageResult<AiDocIndexStatus>>('/admin/ai/index/docs', {
    params: {
      page: query.page,
      size: query.size,
      status: query.status || undefined,
      keyword: query.keyword?.trim() || undefined,
    },
  })
}

/**
 * 触发单篇文档重新切块与向量化索引（POST /api/admin/ai/index/docs/{docId}/reindex）。
 *
 * @param docId 目标文档 ID
 */
export async function reindexAiDoc(docId: string): Promise<void> {
  await http.post<unknown>(
    `/admin/ai/index/docs/${encodeURIComponent(docId)}/reindex`,
    undefined,
    { timeout: 60_000 },
  )
}

/**
 * 触发全站已发布文档全量重建向量索引（POST /api/admin/ai/index/rebuild-all）。
 */
export async function rebuildAllAiIndex(): Promise<void> {
  await http.post<unknown>('/admin/ai/index/rebuild-all', undefined, { timeout: 60_000 })
}

/**
 * 获取指定时间窗口内的 AI 调用量与 Token 消耗统计（GET /api/admin/ai/usage/summary）。
 *
 * @param days 统计天数（默认 30 天）
 * @returns 概览指标、每日趋势以及按模型和场景的聚合报表
 */
export async function getAiUsageSummary(days = 30): Promise<AiUsageSummary> {
  return http.get<AiUsageSummary>('/admin/ai/usage/summary', {
    params: { days },
  })
}

/**
 * 读取管理后台 AI 策略与限流全局设置（GET /api/admin/ai/settings）。
 *
 * @returns 当前生效的 AI 策略与限流参数
 */
export async function getAiSettings(): Promise<AiSettings> {
  return http.get<AiSettings>('/admin/ai/settings')
}

/**
 * 保存管理后台 AI 策略与限流全局设置（PUT /api/admin/ai/settings）。
 *
 * @param payload 更新后的 AI 策略与限流配置
 * @returns 保存后生效的完整设置对象
 */
export async function updateAiSettings(payload: AiSettings): Promise<AiSettings> {
  return http.put<AiSettings, AiSettings>('/admin/ai/settings', payload)
}
