/**
 * 知阁 AI 知识库问答与管理后台类型定义模块。
 * 涵盖门户元信息、会话消息、流式 SSE 事件、模型配置、向量索引、用量统计与限流策略全量契约。
 */

/** AI 问答作用域类型：单篇文章或全部知识库 */
export type AiScopeType = 'DOC' | 'ALL'

/** AI 消息角色类型 */
export type AiMessageRole = 'USER' | 'ASSISTANT'

/** AI 消息最终状态 */
export type AiMessageStatus = 'COMPLETED' | 'STOPPED' | 'FAILED'

/** AI Agent 工具调用步骤状态 */
export type AiToolStepStatus = 'RUNNING' | 'DONE' | 'ERROR'

/** 前端流式生成所处的实时阶段 */
export type AiStreamPhase = 'idle' | 'connecting' | 'searching' | 'thinking' | 'answering'

/** AI 模型用途分类 */
export type AiModelType = 'CHAT' | 'EMBEDDING' | 'RERANK'

/** AI 文档向量索引状态 */
export type AiDocIndexStatusType =
  | 'INDEXED'
  | 'PENDING'
  | 'INDEXING'
  | 'FAILED'
  | 'STALE'
  | 'UNINDEXED'

/** 当前正在阅读的门户文档上下文摘要 */
export interface AiCurrentDoc {
  id: string
  slug: string
  title: string
}

/** 门户可选对话模型项 */
export interface AiChatModelOption {
  id: string
  name: string
  provider: string
  modelName: string
  supportsReasoning: boolean
  isDefault: boolean
}

/** 门户 AI 功能元信息响应（GET /api/ai/meta） */
export interface AiPortalMeta {
  enabled: boolean
  pgVectorReady: boolean
  webSearchReady?: boolean
  hasDefaultChatModel: boolean
  hasDefaultEmbeddingModel: boolean
  defaultChatModelId?: string | null
  chatModels: AiChatModelOption[]
}

/** AI 对话会话概要信息 */
export interface AiSession {
  id: string
  title: string
  scopeType: AiScopeType
  docId?: string | null
  docSlug?: string | null
  docTitle?: string | null
  modelConfigId?: string | null
  strictKbOnly?: boolean
  lastMessageAt: string
}

/** 新建 AI 会话请求载荷 */
export interface CreateAiSessionRequest {
  title?: string
  scopeType: AiScopeType
  docId?: string | null
  modelConfigId?: string | null
  strictKbOnly?: boolean
}

/** 更新 AI 会话设置请求载荷 */
export interface UpdateAiSessionRequest {
  title?: string
  modelConfigId?: string | null
  strictKbOnly?: boolean
}

/** AI 回答引用来源片段（支持站内笔记与 Tavily 联网网页） */
export interface AiCitation {
  /** 引用来源类型：NOTE（站内笔记，缺省默认）或 WEB（联网网页） */
  sourceType?: 'NOTE' | 'WEB' | string | null
  docId?: string | null
  docSlug?: string | null
  docTitle: string
  headingId?: string | null
  headingPath?: string | null
  /** 联网网页引用对应的外部链接（仅 WEB 类型有值） */
  url?: string | null
  snippet?: string | null
  score?: number | null
}

/** AI Agent 工具调用执行步骤 */
export interface AiToolStep {
  stepId?: string | null
  toolName: string
  label: string
  summary?: string | null
  status: AiToolStepStatus
}

/** AI 对话单条消息结构（含前端流式渲染扩展态） */
export interface AiMessage {
  id: string
  /** 纯前端稳定渲染键，避免流结束回填真实雪花 ID 时触发 Vue 组件重挂载闪烁 */
  clientKey?: string
  sessionId: string
  role: AiMessageRole
  content: string
  reasoningContent?: string | null
  citations: AiCitation[]
  toolSteps: AiToolStep[]
  modelConfigId?: string | null
  modelName: string
  promptTokens: number
  completionTokens: number
  totalTokens: number
  status: AiMessageStatus
  createdAt: string
  /** 是否正在流式输出中（纯前端 UI 状态） */
  streaming?: boolean
  /** 对应的错误描述（仅失败态用于展示） */
  errorMessage?: string | null
}

/** 发起流式 AI 问答请求体（POST /api/ai/chat/stream） */
export interface AiChatStreamRequest {
  sessionId?: string | null
  scopeType?: AiScopeType
  docId?: string | null
  modelConfigId?: string | null
  strictKbOnly?: boolean
  message: string
  regenerateMessageId?: string | null
}

/** SSE `reasoning` / `delta` 增量事件载荷 */
export interface AiStreamDeltaPayload {
  delta: string
}

/** SSE `done` 结束事件载荷 */
export interface AiStreamDonePayload {
  sessionId: string
  userMessageId: string
  assistantMessageId: string
  modelName: string
  promptTokens: number
  completionTokens: number
  totalTokens: number
  status: 'COMPLETED' | 'STOPPED'
}

/** SSE `error` 异常事件载荷 */
export interface AiStreamErrorPayload {
  code?: number
  message: string
}

/** SSE 流式回调处理器集合 */
export interface AiChatStreamHandlers {
  onSession?: (session: AiSession) => void
  onStep?: (step: AiToolStep) => void
  onReasoning?: (delta: string) => void
  onDelta?: (delta: string) => void
  onCitations?: (citations: AiCitation[]) => void
  onDone?: (payload: AiStreamDonePayload) => void
  onError?: (payload: AiStreamErrorPayload) => void
}

/** 管理后台 AI 模型配置实体（密钥脱敏展示） */
export interface AiModelConfig {
  id: string
  name: string
  modelType: AiModelType
  provider: string
  baseUrl: string
  modelName: string
  apiKeyMasked?: string | null
  hasApiKey?: boolean
  enabled: boolean
  isDefault: boolean
  supportsReasoning: boolean
  contextWindow?: number | null
  maxTokens?: number | null
  temperature?: number | null
  embeddingDimensions?: number | null
  timeoutSeconds?: number | null
  remark?: string | null
  createdAt?: string | null
  updatedAt?: string | null
}

/** 新增或更新 AI 模型配置请求载荷 */
export interface AiModelConfigSaveRequest {
  name: string
  modelType: AiModelType
  provider: string
  baseUrl: string
  modelName: string
  /** 新增必填或可选（如本地 Ollama），编辑留空表示保持原有密钥不变 */
  apiKey?: string
  enabled: boolean
  isDefault?: boolean
  supportsReasoning?: boolean
  contextWindow?: number | null
  maxTokens?: number | null
  temperature?: number | null
  embeddingDimensions?: number | null
  timeoutSeconds?: number | null
  remark?: string | null
}

/** 模型连通性测试结果 */
export interface AiModelTestResult {
  success: boolean
  latencyMs: number
  message: string
  dimensions?: number | null
  replyPreview?: string | null
}

/** 拉取上游可用模型列表请求载荷 */
export interface AiFetchRemoteModelsRequest {
  provider?: string
  baseUrl: string
  apiKey?: string
  /** 编辑已有渠道且密钥留空时传入，供后端解密复用已存储密钥 */
  sourceModelId?: string | null
}

/** 上游渠道单条可用模型元数据 */
export interface AiRemoteModelItem {
  id: string
  ownedBy?: string | null
  suggestedType: AiModelType
  suggestedReasoning: boolean
  /** 命中 models.dev 本地缓存的上下文窗口长度 */
  contextWindow?: number | null
  /** 命中 models.dev 本地缓存的最大输出 Token 数 */
  maxTokens?: number | null
  /** 命中 models.dev 本地缓存的官方模型名 */
  catalogName?: string | null
  /** 是否命中了本地模型元数据库缓存 */
  catalogMatched?: boolean
}

/** Models.dev 模型元数据库单条匹配参数 */
export interface AiModelCatalogItem {
  id: string
  canonicalId?: string | null
  name?: string | null
  provider?: string | null
  contextWindow?: number | null
  maxTokens?: number | null
  supportsReasoning?: boolean | null
  toolCall?: boolean | null
}

/** Models.dev 模型元数据库本地缓存与后台同步状态 */
export interface AiModelCatalogStatus {
  enabled: boolean
  syncing: boolean
  ready: boolean
  modelCount: number
  providerCount: number
  sourceUrl: string
  syncedAt?: string | null
  lastError?: string | null
}

/** 批量从本地模型元数据库缓存查询模型参数的请求载荷 */
export interface AiModelCatalogLookupRequest {
  provider?: string
  modelNames: string[]
}

/** 上游模型拉取响应结果 */
export interface AiRemoteModelsFetchResult {
  endpoint: string
  latencyMs: number
  models: AiRemoteModelItem[]
}

/** 管理后台 AI 渠道聚合视图实体（New-API 风格） */
export interface AiChannel {
  channelKey: string
  name: string
  provider: string
  baseUrl: string
  apiKeyMasked?: string | null
  hasApiKey: boolean
  enabled: boolean
  remark?: string | null
  modelCount: number
  enabledModelCount: number
  chatCount: number
  embeddingCount: number
  rerankCount: number
  models: AiModelConfig[]
  createdAt?: string | null
  updatedAt?: string | null
}

/** 渠道原子保存请求中的单条模型配置 */
export interface AiChannelModelItemRequest {
  id?: string | null
  name?: string
  modelName: string
  modelType: AiModelType
  enabled: boolean
  isDefault?: boolean
  supportsReasoning?: boolean
  contextWindow?: number | null
  maxTokens?: number | null
  temperature?: number | null
  embeddingDimensions?: number | null
  remark?: string | null
}

/** 渠道原子新增/更新请求载荷 */
export interface AiChannelSaveRequest {
  originalChannelKey?: string | null
  originalModelIds?: string[]
  name: string
  provider: string
  baseUrl: string
  apiKey?: string
  clearApiKey?: boolean
  enabled: boolean
  remark?: string | null
  models: AiChannelModelItemRequest[]
}

/** 渠道批量启停请求载荷 */
export interface AiChannelToggleRequest {
  modelIds: string[]
  enabled: boolean
}

/** 渠道批量删除请求载荷 */
export interface AiChannelDeleteRequest {
  channelKey?: string | null
  modelIds: string[]
}

/** 知识库索引全局汇总信息 */
export interface AiIndexSummary {
  pgVectorReady: boolean
  pgVectorMessage?: string | null
  indexedDocs: number
  totalPublishedDocs: number
  pendingDocs: number
  failedDocs: number
  staleDocs?: number
  totalChunks: number
  embeddingModelId?: string | null
  embeddingModelName?: string | null
  embeddingDimensions?: number | null
  dimensionMismatch?: boolean
  indexedDimensions?: number | null
  lastIndexedAt?: string | null
  rebuilding?: boolean
}

/** 单篇文档的向量索引状态明细 */
export interface AiDocIndexStatus {
  docId: string
  docSlug: string
  docTitle: string
  status: AiDocIndexStatusType | string
  chunkCount: number
  tokenCount?: number | null
  embeddingModelName?: string | null
  embeddingDimensions?: number | null
  lastIndexedAt?: string | null
  errorMessage?: string | null
}

/** 文档索引状态分页查询参数 */
export interface AiIndexDocsQuery {
  page: number
  size: number
  status?: string
  keyword?: string
}

/** 每日 Token 消耗趋势统计点 */
export interface AiDailyUsageItem {
  date: string
  requestCount: number
  promptTokens: number
  completionTokens: number
  totalTokens: number
}

/** 按模型聚合的 Token 用量条目 */
export interface AiModelUsageItem {
  modelConfigId?: string | null
  modelName: string
  provider?: string | null
  modelType?: AiModelType | string | null
  requestCount: number
  promptTokens: number
  completionTokens: number
  totalTokens: number
}

/** 按场景聚合的 Token 用量条目 */
export interface AiSceneUsageItem {
  scene: string
  sceneLabel?: string | null
  requestCount: number
  promptTokens: number
  completionTokens: number
  totalTokens: number
}

/** 管理后台 AI 用量统计汇总（GET /api/admin/ai/usage/summary） */
export interface AiUsageSummary {
  days: number
  todayTokens: number
  todayRequests: number
  last7dTokens: number
  last7dRequests: number
  last30dTokens: number
  last30dRequests: number
  periodTokens?: number
  periodRequests?: number
  dailyTrend: AiDailyUsageItem[]
  byModel: AiModelUsageItem[]
  byScene: AiSceneUsageItem[]
}

/** 管理后台 AI 策略与限流设置 */
export interface AiSettings {
  enabled: boolean
  extraSystemPrompt: string
  topK: number
  minSimilarity: number
  maxAgentSteps: number
  directDocMaxChars: number
  enableQueryRewrite: boolean
  userRateLimitPerMinute: number
  userRateLimitPerDay: number
  adminExemptRateLimit: boolean
  embeddingRpm?: number
}

/** 常见模型供应商预设项（用于新建/编辑模型弹窗一键填充） */
export interface AiProviderPreset {
  key: string
  label: string
  baseUrl: string
  defaultChatModel: string
  defaultEmbeddingModel: string
  defaultRerankModel: string
  requiresApiKey: boolean
  supportsReasoning: boolean
}

/** 内置供应商 Base URL 与默认模型预设列表 */
export const AI_PROVIDER_PRESETS: AiProviderPreset[] = [
  {
    key: 'deepseek',
    label: 'DeepSeek',
    baseUrl: 'https://api.deepseek.com/v1',
    defaultChatModel: 'deepseek-chat',
    defaultEmbeddingModel: '',
    defaultRerankModel: '',
    requiresApiKey: true,
    supportsReasoning: false,
  },
  {
    key: 'openai',
    label: 'OpenAI',
    baseUrl: 'https://api.openai.com/v1',
    defaultChatModel: 'gpt-4o-mini',
    defaultEmbeddingModel: 'text-embedding-3-small',
    defaultRerankModel: '',
    requiresApiKey: true,
    supportsReasoning: false,
  },
  {
    key: 'qwen',
    label: '通义千问 (DashScope)',
    baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1',
    defaultChatModel: 'qwen-plus',
    defaultEmbeddingModel: 'text-embedding-v3',
    defaultRerankModel: 'gte-rerank',
    requiresApiKey: true,
    supportsReasoning: false,
  },
  {
    key: 'zhipu',
    label: '智谱 (BigModel)',
    baseUrl: 'https://open.bigmodel.cn/api/paas/v4',
    defaultChatModel: 'glm-4-plus',
    defaultEmbeddingModel: 'embedding-3',
    defaultRerankModel: 'rerank',
    requiresApiKey: true,
    supportsReasoning: false,
  },
  {
    key: 'siliconflow',
    label: '硅基流动 (SiliconFlow)',
    baseUrl: 'https://api.siliconflow.cn/v1',
    defaultChatModel: 'Qwen/Qwen2.5-72B-Instruct',
    defaultEmbeddingModel: 'BAAI/bge-m3',
    defaultRerankModel: 'BAAI/bge-reranker-v2-m3',
    requiresApiKey: true,
    supportsReasoning: false,
  },
  {
    key: 'ollama',
    label: 'Ollama (本地)',
    baseUrl: 'http://localhost:11434/v1',
    defaultChatModel: 'qwen2.5:14b',
    defaultEmbeddingModel: 'bge-m3',
    defaultRerankModel: '',
    requiresApiKey: false,
    supportsReasoning: false,
  },
  {
    key: 'custom',
    label: '自定义 OpenAI 兼容',
    baseUrl: '',
    defaultChatModel: '',
    defaultEmbeddingModel: '',
    defaultRerankModel: '',
    requiresApiKey: false,
    supportsReasoning: false,
  },
]

/** 模型类型中文标签映射 */
export const AI_MODEL_TYPE_LABELS: Record<AiModelType, string> = {
  CHAT: '对话模型 (Chat)',
  EMBEDDING: '向量模型 (Embedding)',
  RERANK: '重排模型 (Rerank)',
}

/** 业务调用场景中文标签映射 */
export const AI_SCENE_LABELS: Record<string, string> = {
  CHAT: '知识库对话',
  REWRITE: '问题改写',
  EMBEDDING: '文档向量化',
  QUERY_EMBEDDING: '检索向量化',
  RERANK: '结果重排',
  TEST: '连通性测试',
}
