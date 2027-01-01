/**
 * 知阁门户 AI 知识库问答全局状态 Store。
 * 统一托管门户 AI 元信息、当前阅读文章上下文、右侧抽屉与宽屏状态、
 * 历史会话增删改查、流式对话状态机以及跨文档切换不打断对话的柔和提示。
 */
import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import {
  deleteAiSession,
  getAiPortalMeta,
  listAiSessionMessages,
  listAiSessions,
  streamAiChat,
  updateAiSession,
} from '@/api/ai'
import { ApiError } from '@/api/http'
import type {
  AiChatModelOption,
  AiCitation,
  AiCurrentDoc,
  AiMessage,
  AiPortalMeta,
  AiScopeType,
  AiSession,
  AiStreamPhase,
  AiToolStep,
} from '@/types/ai'
import { toastError, toastSuccess } from '@/utils/feedback'

/** 停靠分栏宽度在 localStorage 中的持久化键名 */
const DOCK_WIDTH_STORAGE_KEY = 'zhige-ai-dock-width'
/** 默认停靠分栏宽度（像素） */
export const DEFAULT_AI_DOCK_WIDTH = 408
/** 停靠分栏最小宽度（像素） */
export const MIN_AI_DOCK_WIDTH = 340
/** 停靠分栏最大宽度（像素） */
export const MAX_AI_DOCK_WIDTH = 560

/** AI 工作台展示形态：关闭 / 右侧并排停靠分栏 / 居中双栏聚焦弹窗 */
export type AiViewMode = 'closed' | 'docked' | 'modal'

/** 输入框待附带的划词引用上下文 */
export interface AiPendingQuote {
  /** 用户划选的正文片段 */
  text: string
  /** 来源文章标题 */
  docTitle: string | null
}

/** 单篇文章顶部内联 AI 摘要运行态 */
export interface AiInlineSummaryState {
  /** 对应的后端会话 ID（用于一键转入右侧分栏继续追问） */
  sessionId: string | null
  /** 摘要 Markdown 内容 */
  content: string
  /** 是否正在流式生成摘要 */
  streaming: boolean
  /** 异常提示文本 */
  error: string | null
  /** 内联摘要卡片是否展开 */
  expanded: boolean
}

/**
 * 裁剪并修正停靠分栏宽度在合法像素区间内。
 *
 * @param width 原始目标宽度
 * @returns 限制在 `[MIN_AI_DOCK_WIDTH, MAX_AI_DOCK_WIDTH]` 内的整数像素值
 */
function clampDockWidth(width: number): number {
  if (!Number.isFinite(width)) return DEFAULT_AI_DOCK_WIDTH
  return Math.round(Math.min(MAX_AI_DOCK_WIDTH, Math.max(MIN_AI_DOCK_WIDTH, width)))
}

/**
 * 从 localStorage 读取右侧停靠分栏宽度偏好。
 *
 * @returns 合法的像素宽度值
 */
function readDockWidthPreference(): number {
  try {
    const raw = window.localStorage.getItem(DOCK_WIDTH_STORAGE_KEY)
    if (!raw) return DEFAULT_AI_DOCK_WIDTH
    return clampDockWidth(Number.parseInt(raw, 10))
  } catch {
    return DEFAULT_AI_DOCK_WIDTH
  }
}

/**
 * 生成前端流式占位消息的唯一临时 ID。
 *
 * @param prefix 角色前缀
 * @returns 唯一临时字符串 ID
 */
function createTempId(prefix: string): string {
  return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`
}

/**
 * 生成默认的空元信息快照。
 *
 * @returns 禁用状态的 AI 门户元信息
 */
function createEmptyMeta(): AiPortalMeta {
  return {
    enabled: false,
    pgVectorReady: false,
    webSearchReady: false,
    hasDefaultChatModel: false,
    hasDefaultEmbeddingModel: false,
    defaultChatModelId: null,
    chatModels: [],
  }
}

/**
 * 门户 AI 助手状态 Store。
 */
export const useAiStore = defineStore('ai', () => {
  const meta = ref<AiPortalMeta>(createEmptyMeta())
  const metaLoaded = ref(false)
  const metaLoading = ref(false)

  /** 当前阅读中的文章信息（仅在 `/notes/:slug` 有值，首页为 null） */
  const currentDoc = ref<AiCurrentDoc | null>(null)
  /** 当前文章是否处于原地编辑态（编辑态隐藏右下角浮动球） */
  const editorActive = ref(false)

  /** 当前 AI 工作台展示形态（closed / docked / modal） */
  const viewMode = ref<AiViewMode>('closed')
  /** 右侧停靠分栏宽度（像素，桌面端支持拖拽调节） */
  const dockWidth = ref<number>(readDockWidthPreference())
  /** 是否正在拖拽调整右侧停靠分栏宽度（拖拽期间关闭布局过渡动画以保证 60fps 跟手） */
  const isResizingDock = ref(false)
  /** 停靠态下的历史会话抽屉开关；聚焦弹窗模式下左侧历史栏常驻可折叠 */
  const historyPanelOpen = ref(false)
  /** 聚焦弹窗模式下左侧常驻历史栏是否折叠 */
  const modalSidebarCollapsed = ref(false)
  /** 输入框附带的划词引用片段（来自阅读区划词「问 AI」） */
  const pendingQuote = ref<AiPendingQuote | null>(null)
  /** 输入框聚焦递增信号（触发后对话面板自动聚焦到输入框） */
  const composerFocusSeq = ref(0)
  /** 按文章 ID 缓存的顶部内联 AI 摘要状态 */
  const inlineSummaries = ref<Record<string, AiInlineSummaryState>>({})
  /** 内联摘要流式请求中止控制器映射（按文章 ID 隔离） */
  const inlineSummaryAborters = new Map<string, AbortController>()

  /** 是否处于任意可见打开态（兼容旧属性名） */
  const drawerOpen = computed<boolean>(() => viewMode.value !== 'closed')
  /** 当前是否处于右侧并排停靠态（供根壳层与阅读骨架协调让位） */
  const isDockedOpen = computed<boolean>(() => viewMode.value === 'docked')
  /** 当前是否处于双栏居中聚焦态（兼容旧宽屏判断） */
  const wideMode = computed<boolean>(() => viewMode.value === 'modal')

  const sessions = ref<AiSession[]>([])
  const sessionsLoading = ref(false)
  const activeSessionId = ref<string | null>(null)
  const messages = ref<AiMessage[]>([])
  const messagesLoading = ref(false)

  /** 新建或当前草稿对话选定的作用域与模型设置 */
  const draftScopeType = ref<AiScopeType>('ALL')
  const draftModelConfigId = ref<string | null>(null)

  /** 流式生成运行态、实时阶段与中止控制器 */
  const isStreaming = ref(false)
  const streamPhase = ref<AiStreamPhase>('idle')
  let abortController: AbortController | null = null
  let pendingMetaPromise: Promise<AiPortalMeta> | null = null

  /** 帧平滑流式输出队列（兼顾逐字流畅打字感与高吞吐防主线程卡顿） */
  let activeStreamTarget: AiMessage | null = null
  let pendingReasoningQueue = ''
  let pendingContentQueue = ''
  let streamRafId: number | null = null

  /**
   * 取消当前挂起的流式平滑渲染帧调度。
   */
  function cancelStreamFrame(): void {
    if (streamRafId !== null) {
      window.cancelAnimationFrame(streamRafId)
      streamRafId = null
    }
  }

  /**
   * 安全截取指定数量的 Unicode 码点前缀，避免在中文 Emoji 或代理对中间截断导致乱码。
   *
   * @param text 待截取字符串
   * @param maxUnits 期望截取的字符数
   * @returns 截取后的前缀与剩余尾部
   */
  function sliceSafeChunk(text: string, maxUnits: number): { head: string; rest: string } {
    if (text.length <= maxUnits) {
      return { head: text, rest: '' }
    }
    let cut = maxUnits
    const code = text.charCodeAt(cut - 1)
    // 若截断点恰好落在 UTF-16 高代理项，向后顺延一位保持代理对完整
    if (code >= 0xd800 && code <= 0xdbff && cut < text.length) {
      cut += 1
    }
    return {
      head: text.slice(0, cut),
      rest: text.slice(cut),
    }
  }

  /**
   * 立即将帧队列中全部剩余的思考与正文内容刷入目标消息并重置队列。
   *
   * @param target 可选指定消息对象；省略时使用当前活跃流消息
   */
  function flushStreamQueues(target?: AiMessage | null): void {
    cancelStreamFrame()
    const msg = target ?? activeStreamTarget
    if (msg) {
      if (pendingReasoningQueue) {
        msg.reasoningContent = `${msg.reasoningContent ?? ''}${pendingReasoningQueue}`
      }
      if (pendingContentQueue) {
        msg.content += pendingContentQueue
      }
    }
    pendingReasoningQueue = ''
    pendingContentQueue = ''
  }

  /**
   * 调度下一帧的平滑流式消费：按队列积压量自适应调节每帧输出字符数，
   * 既能把突发 TCP 分包平滑展开为自然流式，又能在高吞吐时实时追平不掉帧。
   */
  function scheduleStreamDrain(): void {
    if (streamRafId !== null || !activeStreamTarget) return
    streamRafId = window.requestAnimationFrame(() => {
      streamRafId = null
      const msg = activeStreamTarget
      if (!msg) {
        pendingReasoningQueue = ''
        pendingContentQueue = ''
        return
      }

      if (pendingReasoningQueue.length > 0) {
        const step = Math.max(3, Math.ceil(pendingReasoningQueue.length / 5))
        const { head, rest } = sliceSafeChunk(pendingReasoningQueue, step)
        pendingReasoningQueue = rest
        msg.reasoningContent = `${msg.reasoningContent ?? ''}${head}`
        if (!msg.content) {
          streamPhase.value = 'thinking'
        }
      } else if (pendingContentQueue.length > 0) {
        const step = Math.max(2, Math.ceil(pendingContentQueue.length / 6))
        const { head, rest } = sliceSafeChunk(pendingContentQueue, step)
        pendingContentQueue = rest
        msg.content += head
        streamPhase.value = 'answering'
      }

      if (pendingReasoningQueue.length > 0 || pendingContentQueue.length > 0) {
        scheduleStreamDrain()
      }
    })
  }

  /** 当前激活的历史会话对象 */
  const activeSession = computed<AiSession | null>(() => {
    if (!activeSessionId.value) return null
    return sessions.value.find((item) => item.id === activeSessionId.value) ?? null
  })

  /** 有效展示的问答作用域（有激活会话时以会话锁定范围为准，空会话时跟随 draftScopeType） */
  const effectiveScopeType = computed<AiScopeType>(() => {
    if (activeSession.value) return activeSession.value.scopeType
    if (draftScopeType.value === 'DOC' && !currentDoc.value) return 'ALL'
    return draftScopeType.value
  })

  /** 当前有效关联的目标文章标题（用于顶部范围展示与空状态提示） */
  const effectiveDocTitle = computed<string | null>(() => {
    if (activeSession.value?.scopeType === 'DOC') {
      return activeSession.value.docTitle || currentDoc.value?.title || '指定文章'
    }
    if (effectiveScopeType.value === 'DOC') {
      return currentDoc.value?.title ?? null
    }
    return null
  })

  /** 当前选中的对话模型 ID */
  const selectedModelId = computed<string | null>(() => {
    const candidate = activeSession.value?.modelConfigId ?? draftModelConfigId.value
    if (candidate && meta.value.chatModels.some((item) => item.id === candidate)) {
      return candidate
    }
    return meta.value.defaultChatModelId ?? meta.value.chatModels[0]?.id ?? null
  })

  /** 当前选中的对话模型详情对象 */
  const selectedModel = computed<AiChatModelOption | null>(() => {
    const id = selectedModelId.value
    if (!id) return null
    return meta.value.chatModels.find((item) => item.id === id) ?? null
  })

  /**
   * 判定当前是否处于「跨文档阅读切换」提示场景：
   * 正在讨论《文章 A》，但用户已经导航到《文章 B》且对话中已有内容。
   */
  const docMismatchNotice = computed<{ sessionDocTitle: string; currentDoc: AiCurrentDoc } | null>(
    () => {
      const doc = currentDoc.value
      const session = activeSession.value
      if (!doc || !session || session.scopeType !== 'DOC' || !session.docId) return null
      if (session.docId === doc.id) return null
      return {
        sessionDocTitle: session.docTitle || '上一篇文章',
        currentDoc: doc,
      }
    },
  )

  /**
   * 拉取门户端 AI 元信息（并发调用自动合并），并根据当前文档初始化默认模型。
   *
   * @param force 是否忽略本地缓存强制刷新
   * @returns 最新门户 AI 元信息
   */
  async function fetchMeta(force = false): Promise<AiPortalMeta> {
    if (metaLoaded.value && !force) return meta.value
    if (pendingMetaPromise && !force) return pendingMetaPromise

    metaLoading.value = true
    pendingMetaPromise = getAiPortalMeta()
      .then((data) => {
        meta.value = data
        metaLoaded.value = true
        if (!draftModelConfigId.value && data.defaultChatModelId) {
          draftModelConfigId.value = data.defaultChatModelId
        } else if (
          draftModelConfigId.value &&
          !data.chatModels.some((item) => item.id === draftModelConfigId.value)
        ) {
          draftModelConfigId.value = data.defaultChatModelId ?? data.chatModels[0]?.id ?? null
        }
        return data
      })
      .catch((error: unknown) => {
        console.warn('拉取 AI 门户元信息失败：', error)
        meta.value = createEmptyMeta()
        metaLoaded.value = true
        return meta.value
      })
      .finally(() => {
        metaLoading.value = false
        pendingMetaPromise = null
      })

    return pendingMetaPromise
  }

  /**
   * 同步当前正在阅读的文档上下文；若无进行中会话，自动将默认范围切为「当前文章」或「全部知识库」。
   *
   * @param doc 当前文档摘要，位于首页或无文档时传 null
   */
  function setCurrentDoc(doc: AiCurrentDoc | null): void {
    currentDoc.value = doc
    // 无激活会话且无消息时，智能匹配当前页面推荐作用域
    if (!activeSessionId.value && messages.value.length === 0) {
      draftScopeType.value = doc ? 'DOC' : 'ALL'
    }
  }

  /**
   * 同步当前笔记页是否处于管理员原地编辑态。
   *
   * @param active 处于编辑态时为 true
   */
  function setEditorActive(active: boolean): void {
    editorActive.value = active
    if (active && viewMode.value !== 'closed') {
      viewMode.value = 'closed'
    }
  }

  /**
   * 显式设置 AI 工作台形态（关闭 / 右侧并排停靠 / 居中双栏聚焦）。
   *
   * @param mode 目标形态
   */
  function setViewMode(mode: AiViewMode): void {
    const prev = viewMode.value
    viewMode.value = mode
    if (mode !== 'closed') {
      if (mode === 'modal') {
        historyPanelOpen.value = false
      }
      if (!activeSessionId.value && messages.value.length === 0) {
        draftScopeType.value = currentDoc.value ? 'DOC' : 'ALL'
      }
      if (prev === 'closed') {
        void fetchSessions()
      }
    }
  }

  /** 切换右侧并排停靠工作台展开/收起状态，首次展开时自动同步历史会话列表 */
  function toggleDrawer(): void {
    if (viewMode.value !== 'closed') {
      setViewMode('closed')
      return
    }
    setViewMode('docked')
  }

  /**
   * 显式打开或关闭 AI 工作台（打开时默认进入右侧并排停靠分栏）。
   *
   * @param open 目标展开状态
   */
  function setDrawerOpen(open: boolean): void {
    setViewMode(open ? 'docked' : 'closed')
  }

  /** 在右侧停靠分栏与居中双栏聚焦视图之间一键切换 */
  function toggleWideMode(): void {
    if (viewMode.value === 'modal') {
      setViewMode('docked')
    } else {
      setViewMode('modal')
    }
  }

  /**
   * 更新右侧停靠分栏宽度并可选持久化到 localStorage。
   *
   * @param width 目标宽度（像素）
   * @param persist 是否写入本地持久化存储
   */
  function setDockWidth(width: number, persist = false): void {
    const clamped = clampDockWidth(width)
    dockWidth.value = clamped
    if (persist) {
      try {
        window.localStorage.setItem(DOCK_WIDTH_STORAGE_KEY, String(clamped))
      } catch {
        // 忽略存储受限异常
      }
    }
  }

  /**
   * 设置拖拽调整停靠宽度状态标记。
   *
   * @param resizing 是否正在拖拽
   */
  function setResizingDock(resizing: boolean): void {
    isResizingDock.value = resizing
  }

  /**
   * 切换居中双栏聚焦模式下的左侧历史会话栏折叠状态。
   *
   * @param collapsed 可选目标折叠状态；不传则取反
   */
  function toggleModalSidebar(collapsed?: boolean): void {
    modalSidebarCollapsed.value =
      typeof collapsed === 'boolean' ? collapsed : !modalSidebarCollapsed.value
  }

  /**
   * 设置或清空输入框附带的划词引用片段。
   *
   * @param quote 待附带的引用信息；传 null 时清除
   */
  function setPendingQuote(quote: AiPendingQuote | null): void {
    pendingQuote.value = quote
  }

  /** 触发输入框获得焦点的响应信号 */
  function requestComposerFocus(): void {
    composerFocusSeq.value += 1
  }

  /**
   * 从文章划词浮条、顶部 AI 导读条或底部追问条触发上下文问答。
   * 若当前正在同篇文章的会话中则无缝续聊，否则自动为目标范围开启新对话（旧会话保留在历史中）。
   *
   * @param options 上下文触发参数
   */
  async function triggerContextualAsk(options: {
    prompt?: string
    scope?: AiScopeType
    mode?: 'docked' | 'modal'
    quote?: string
    autoSend?: boolean
  }): Promise<void> {
    const targetMode = options.mode ?? 'docked'
    const targetScope: AiScopeType =
      options.scope === 'DOC' && currentDoc.value ? 'DOC' : options.scope ?? (currentDoc.value ? 'DOC' : 'ALL')

    setViewMode(targetMode)

    // 检查当前激活会话是否与本次上下文兼容，不兼容时温和开启新对话
    const active = activeSession.value
    const sameDocSession =
      targetScope === 'DOC' &&
      active &&
      active.scopeType === 'DOC' &&
      active.docId === currentDoc.value?.id
    const sameAllSession = targetScope === 'ALL' && active && active.scopeType === 'ALL'

    if (!sameDocSession && !sameAllSession) {
      if (activeSessionId.value || messages.value.length > 0) {
        startNewChat(targetScope)
      } else {
        draftScopeType.value = targetScope
      }
    }

    const cleanQuote = options.quote?.trim() ?? ''
    if (options.autoSend && options.prompt?.trim()) {
      pendingQuote.value = null
      await sendMessage(options.prompt.trim())
      return
    }

    if (cleanQuote) {
      pendingQuote.value = {
        text: cleanQuote,
        docTitle: currentDoc.value?.title ?? null,
      }
    }
    requestComposerFocus()
  }

  /**
   * 获取指定文章的顶部内联 AI 摘要状态（若不存在返回 null）。
   *
   * @param docId 文章 ID
   * @returns 内联摘要状态对象或 null
   */
  function getInlineSummary(docId: string): AiInlineSummaryState | null {
    return inlineSummaries.value[docId] ?? null
  }

  /**
   * 折叠或展开指定文章的顶部内联 AI 摘要卡片。
   *
   * @param docId 文章 ID
   * @param expanded 目标展开状态
   */
  function setInlineSummaryExpanded(docId: string, expanded: boolean): void {
    const state = inlineSummaries.value[docId]
    if (state) {
      state.expanded = expanded
    }
  }

  /**
   * 中止指定文章正在进行的顶部内联 AI 摘要流式生成。
   *
   * @param docId 文章 ID
   */
  function stopInlineSummary(docId: string): void {
    const aborter = inlineSummaryAborters.get(docId)
    if (aborter) {
      aborter.abort()
      inlineSummaryAborters.delete(docId)
    }
    const state = inlineSummaries.value[docId]
    if (state) {
      state.streaming = false
    }
  }

  /**
   * 在文章顶部原地流式生成精炼 AI 摘要，并保留会话 ID 以便一键转入右侧分栏继续追问。
   *
   * @param doc 目标文章上下文
   * @param force 是否忽略已缓存摘要强制重新生成
   */
  async function generateInlineSummary(doc: AiCurrentDoc, force = false): Promise<void> {
    const existing = inlineSummaries.value[doc.id]
    if (existing && !force) {
      if (existing.streaming) {
        existing.expanded = true
        return
      }
      if (existing.content.trim()) {
        existing.expanded = true
        return
      }
    }

    if (!meta.value.hasDefaultChatModel && meta.value.chatModels.length === 0) {
      toastError('尚未配置可用的对话模型，请先前往管理后台配置')
      return
    }

    stopInlineSummary(doc.id)

    const nextState: AiInlineSummaryState = {
      sessionId: null,
      content: '',
      streaming: true,
      error: null,
      expanded: true,
    }
    inlineSummaries.value = {
      ...inlineSummaries.value,
      [doc.id]: nextState,
    }
    const reactiveState = inlineSummaries.value[doc.id]!
    const controller = new AbortController()
    inlineSummaryAborters.set(doc.id, controller)

    const summaryPrompt =
      '请用简洁清晰的中文为这篇文章生成一份阅读导读摘要：先用 1 句话概括核心主题，再用 3~4 条要点提炼最关键的结论或实践价值，整体控制在 220 字以内，不要寒暄。'

    try {
      await streamAiChat(
        {
          sessionId: null,
          scopeType: 'DOC',
          docId: doc.id,
          modelConfigId: selectedModelId.value,
          message: summaryPrompt,
        },
        {
          onSession: (created) => {
            reactiveState.sessionId = created.id
            upsertSession(created)
          },
          onStep: () => {
            // 顶部精简摘要卡片不展开工具调试步骤，保持阅读面安静
          },
          onReasoning: () => {
            // 顶部导读聚焦直接结论，不展示冗长思考过程
          },
          onDelta: (delta) => {
            reactiveState.content += delta
          },
          onCitations: () => {
            // 当前文章摘要无需额外展示跨文档引用
          },
          onDone: (done) => {
            reactiveState.sessionId = done.sessionId
            reactiveState.streaming = false
          },
          onError: (err) => {
            reactiveState.streaming = false
            reactiveState.error = err.message || '摘要生成失败，请稍后重试'
          },
        },
        controller.signal,
      )
    } catch (error: unknown) {
      if (error instanceof DOMException && error.name === 'AbortError') {
        reactiveState.streaming = false
        return
      }
      console.error('生成文章顶部 AI 摘要失败：', error)
      reactiveState.streaming = false
      reactiveState.error =
        error instanceof ApiError
          ? error.message
          : error instanceof Error
            ? error.message
            : '生成摘要失败，请稍后重试'
    } finally {
      if (inlineSummaryAborters.get(doc.id) === controller) {
        inlineSummaryAborters.delete(doc.id)
      }
      reactiveState.streaming = false
    }
  }

  /**
   * 将文章顶部内联摘要对应的会话无缝移交至右侧并排停靠分栏继续追问。
   *
   * @param docId 目标文章 ID
   */
  async function continueSummaryInSidebar(docId: string): Promise<void> {
    const state = inlineSummaries.value[docId]
    setViewMode('docked')
    if (state?.sessionId) {
      await selectSession(state.sessionId)
    } else if (currentDoc.value?.id === docId) {
      startNewChat('DOC')
    }
    requestComposerFocus()
  }

  /**
   * 切换历史会话子面板显示状态。
   *
   * @param open 可选目标状态；不传则取反
   */
  function toggleHistoryPanel(open?: boolean): void {
    historyPanelOpen.value = typeof open === 'boolean' ? open : !historyPanelOpen.value
    if (historyPanelOpen.value) {
      void fetchSessions()
    }
  }

  /**
   * 拉取当前用户的历史会话列表。
   *
   * @returns 最新会话数组
   */
  async function fetchSessions(): Promise<AiSession[]> {
    sessionsLoading.value = true
    try {
      const list = await listAiSessions()
      sessions.value = list
      return list
    } catch (error: unknown) {
      console.warn('加载 AI 历史会话列表失败：', error)
      return sessions.value
    } finally {
      sessionsLoading.value = false
    }
  }

  /**
   * 将会话插入或提升至会话列表顶部，保持最近活跃顺序。
   *
   * @param session 最新会话概要
   */
  function upsertSession(session: AiSession): void {
    const idx = sessions.value.findIndex((item) => item.id === session.id)
    if (idx >= 0) {
      sessions.value.splice(idx, 1)
    }
    sessions.value.unshift(session)
  }

  /**
   * 开启全新的空白草稿会话（默认不打断服务端直到发送首条消息）。
   *
   * @param preferredScope 指定初始作用域；省略时在文章页默认 DOC、首页默认 ALL
   */
  function startNewChat(preferredScope?: AiScopeType): void {
    stopStreaming()
    activeSessionId.value = null
    messages.value = []
    historyPanelOpen.value = false
    if (preferredScope === 'DOC' && currentDoc.value) {
      draftScopeType.value = 'DOC'
    } else if (preferredScope === 'ALL') {
      draftScopeType.value = 'ALL'
    } else {
      draftScopeType.value = currentDoc.value ? 'DOC' : 'ALL'
    }
  }

  /**
   * 切换并加载指定历史会话的消息记录。
   *
   * @param sessionId 目标会话 ID
   */
  async function selectSession(sessionId: string): Promise<void> {
    if (activeSessionId.value === sessionId && messages.value.length > 0) {
      historyPanelOpen.value = false
      return
    }
    stopStreaming()
    activeSessionId.value = sessionId
    historyPanelOpen.value = false
    messagesLoading.value = true
    try {
      const list = await listAiSessionMessages(sessionId)
      if (activeSessionId.value !== sessionId) return
      messages.value = list.map((item) => ({
        ...item,
        clientKey: item.clientKey || item.id,
      }))
    } catch (error: unknown) {
      if (activeSessionId.value === sessionId) {
        messages.value = []
      }
      toastError(error instanceof ApiError ? error.message : '加载对话消息失败')
    } finally {
      messagesLoading.value = false
    }
  }

  /**
   * 重命名指定历史会话。
   *
   * @param sessionId 目标会话 ID
   * @param title 新标题
   * @returns 更新成功返回 true
   */
  async function renameSession(sessionId: string, title: string): Promise<boolean> {
    const trimmed = title.trim()
    if (!trimmed) return false
    try {
      const updated = await updateAiSession(sessionId, { title: trimmed })
      upsertSession(updated)
      toastSuccess('会话标题已更新')
      return true
    } catch (error: unknown) {
      toastError(error instanceof ApiError ? error.message : '重命名会话失败')
      return false
    }
  }

  /**
   * 删除指定历史会话；若删除的是当前激活会话，自动回到新对话空白态。
   *
   * @param sessionId 待删除的会话 ID
   */
  async function removeSession(sessionId: string): Promise<void> {
    try {
      await deleteAiSession(sessionId)
      sessions.value = sessions.value.filter((item) => item.id !== sessionId)
      if (activeSessionId.value === sessionId) {
        startNewChat()
      }
      toastSuccess('已删除该历史会话')
    } catch (error: unknown) {
      toastError(error instanceof ApiError ? error.message : '删除会话失败')
    }
  }

  /**
   * 切换问答作用域胶囊（「当前文章」或「全部知识库」）。
   * 若当前正在已有会话中，温和开启对应范围的新对话（保留旧会话在历史列表中）。
   *
   * @param scope 目标作用域
   */
  function switchScope(scope: AiScopeType): void {
    if (scope === 'DOC' && !currentDoc.value) return
    if (!activeSessionId.value && messages.value.length === 0) {
      draftScopeType.value = scope
      return
    }
    if (effectiveScopeType.value === scope && !docMismatchNotice.value) return
    startNewChat(scope)
  }

  /**
   * 切换对话模型；若存在已创建的激活会话则同步持久化到后端。
   *
   * @param modelConfigId 目标对话模型配置 ID
   */
  async function selectModel(modelConfigId: string): Promise<void> {
    draftModelConfigId.value = modelConfigId
    const session = activeSession.value
    if (!session) return
    try {
      const updated = await updateAiSession(session.id, { modelConfigId })
      upsertSession(updated)
    } catch (error: unknown) {
      console.warn('同步会话模型配置失败：', error)
    }
  }

  /** 中止当前正在进行的流式生成，并将占位助手消息标记为 STOPPED */
  function stopStreaming(): void {
    cancelStreamFrame()
    pendingReasoningQueue = ''
    pendingContentQueue = ''
    activeStreamTarget = null
    streamPhase.value = 'idle'
    if (!abortController) return
    abortController.abort()
    abortController = null
    isStreaming.value = false
    const last = messages.value[messages.value.length - 1]
    if (last && last.role === 'ASSISTANT' && last.streaming) {
      last.streaming = false
      last.status = 'STOPPED'
    }
  }

  /**
   * 更新或追加一条 Agent 工具调用步骤到目标助手消息中（优先按 stepId 精准匹配，避免多次检索相互覆盖）。
   *
   * @param targetMsg 正在流式接收的助手消息对象
   * @param step 服务端推送的工具步骤事件
   */
  function mergeToolStep(targetMsg: AiMessage, step: AiToolStep): void {
    let idx = -1
    if (step.stepId) {
      idx = targetMsg.toolSteps.findIndex((item) => item.stepId === step.stepId)
    }
    if (idx < 0) {
      for (let i = targetMsg.toolSteps.length - 1; i >= 0; i -= 1) {
        const candidate = targetMsg.toolSteps[i]
        if (
          candidate &&
          candidate.toolName === step.toolName &&
          candidate.status === 'RUNNING'
        ) {
          idx = i
          break
        }
      }
    }
    if (idx >= 0) {
      targetMsg.toolSteps[idx] = { ...targetMsg.toolSteps[idx], ...step }
    } else {
      targetMsg.toolSteps.push({ ...step })
    }
  }

  /**
   * 发送用户问题并消费后端 SSE 流式响应，实时更新步骤、思考过程、正文、引用和 Token 角标。
   *
   * @param rawContent 用户提问文本
   * @param regenerateMessageId 若为「重新生成」，传入原助手消息 ID
   */
  async function sendMessage(rawContent: string, regenerateMessageId?: string): Promise<void> {
    const text = rawContent.trim()
    if (!text || isStreaming.value) return
    if (!meta.value.hasDefaultChatModel && meta.value.chatModels.length === 0) {
      toastError('尚未配置可用的对话模型，请先前往管理后台配置')
      return
    }

    const session = activeSession.value
    const scopeType: AiScopeType = session
      ? session.scopeType
      : draftScopeType.value === 'DOC' && currentDoc.value
        ? 'DOC'
        : 'ALL'
    const docId =
      scopeType === 'DOC' ? (session?.docId ?? currentDoc.value?.id ?? null) : null
    const modelConfigId = selectedModelId.value

    const nowIso = new Date().toISOString()
    let assistantMsg: AiMessage
    let userMsg: AiMessage | null = null

    if (regenerateMessageId) {
      const targetIdx = messages.value.findIndex((item) => item.id === regenerateMessageId)
      if (targetIdx >= 0) {
        const existing = messages.value[targetIdx]!
        existing.content = ''
        existing.reasoningContent = ''
        existing.citations = []
        existing.toolSteps = []
        existing.promptTokens = 0
        existing.completionTokens = 0
        existing.totalTokens = 0
        existing.status = 'COMPLETED'
        existing.streaming = true
        existing.errorMessage = null
        assistantMsg = existing
      } else {
        const tempAssistantId = createTempId('assistant')
        assistantMsg = {
          id: tempAssistantId,
          clientKey: tempAssistantId,
          sessionId: session?.id ?? '',
          role: 'ASSISTANT',
          content: '',
          reasoningContent: '',
          citations: [],
          toolSteps: [],
          modelConfigId,
          modelName: selectedModel.value?.modelName ?? '',
          promptTokens: 0,
          completionTokens: 0,
          totalTokens: 0,
          status: 'COMPLETED',
          createdAt: nowIso,
          streaming: true,
        }
        messages.value.push(assistantMsg)
        // 重新取回 Vue 响应式 Proxy 引用，确保流式增量写入能实时触发 UI 重渲染
        assistantMsg = messages.value[messages.value.length - 1]!
      }
    } else {
      const tempUserId = createTempId('user')
      const tempAssistantId = createTempId('assistant')
      userMsg = {
        id: tempUserId,
        clientKey: tempUserId,
        sessionId: session?.id ?? '',
        role: 'USER',
        content: text,
        citations: [],
        toolSteps: [],
        modelName: '',
        promptTokens: 0,
        completionTokens: 0,
        totalTokens: 0,
        status: 'COMPLETED',
        createdAt: nowIso,
      }
      assistantMsg = {
        id: tempAssistantId,
        clientKey: tempAssistantId,
        sessionId: session?.id ?? '',
        role: 'ASSISTANT',
        content: '',
        reasoningContent: '',
        citations: [],
        toolSteps: [],
        modelConfigId,
        modelName: selectedModel.value?.modelName ?? '',
        promptTokens: 0,
        completionTokens: 0,
        totalTokens: 0,
        status: 'COMPLETED',
        createdAt: nowIso,
        streaming: true,
      }
      messages.value.push(userMsg, assistantMsg)
      // 必须取回数组内的响应式 Proxy，否则直接修改原始对象会绕过 Vue 响应式导致看不到流式过程
      userMsg = messages.value[messages.value.length - 2]!
      assistantMsg = messages.value[messages.value.length - 1]!
    }

    const controller = new AbortController()
    abortController = controller
    activeStreamTarget = assistantMsg
    pendingReasoningQueue = ''
    pendingContentQueue = ''
    isStreaming.value = true
    streamPhase.value = 'connecting'

    try {
      await streamAiChat(
        {
          sessionId: session?.id ?? null,
          scopeType,
          docId,
          modelConfigId,
          message: text,
          ...(regenerateMessageId ? { regenerateMessageId } : {}),
        },
        {
          onSession: (nextSession) => {
            upsertSession(nextSession)
            activeSessionId.value = nextSession.id
            if (userMsg) userMsg.sessionId = nextSession.id
            assistantMsg.sessionId = nextSession.id
          },
          onStep: (step) => {
            mergeToolStep(assistantMsg, step)
            if (step.status === 'RUNNING') {
              streamPhase.value = 'searching'
            } else if (
              streamPhase.value === 'searching' &&
              !assistantMsg.toolSteps.some((item) => item.status === 'RUNNING')
            ) {
              streamPhase.value = assistantMsg.content ? 'answering' : 'connecting'
            }
          },
          onReasoning: (delta) => {
            if (!assistantMsg.content && !pendingContentQueue) {
              streamPhase.value = 'thinking'
            }
            pendingReasoningQueue += delta
            scheduleStreamDrain()
          },
          onDelta: (delta) => {
            streamPhase.value = 'answering'
            pendingContentQueue += delta
            scheduleStreamDrain()
          },
          onCitations: (citations: AiCitation[]) => {
            assistantMsg.citations = citations
          },
          onDone: (donePayload) => {
            flushStreamQueues(assistantMsg)
            activeSessionId.value = donePayload.sessionId
            if (userMsg && donePayload.userMessageId) {
              userMsg.id = donePayload.userMessageId
            }
            if (donePayload.assistantMessageId) {
              assistantMsg.id = donePayload.assistantMessageId
            }
            assistantMsg.modelName = donePayload.modelName || assistantMsg.modelName
            assistantMsg.promptTokens = donePayload.promptTokens
            assistantMsg.completionTokens = donePayload.completionTokens
            assistantMsg.totalTokens = donePayload.totalTokens
            assistantMsg.status = donePayload.status
            assistantMsg.streaming = false
            // 确保没有遗留停留在 RUNNING 的工具步骤
            assistantMsg.toolSteps.forEach((step) => {
              if (step.status === 'RUNNING') {
                step.status = donePayload.status === 'STOPPED' ? 'ERROR' : 'DONE'
              }
            })
            const current = sessions.value.find((item) => item.id === donePayload.sessionId)
            if (current) {
              current.lastMessageAt = new Date().toISOString()
              upsertSession(current)
            }
          },
          onError: (errPayload) => {
            flushStreamQueues(assistantMsg)
            assistantMsg.streaming = false
            assistantMsg.status = 'FAILED'
            assistantMsg.errorMessage = errPayload.message
            toastError(errPayload.message)
          },
        },
        controller.signal,
      )
    } catch (error: unknown) {
      if (error instanceof DOMException && error.name === 'AbortError') {
        cancelStreamFrame()
        pendingReasoningQueue = ''
        pendingContentQueue = ''
        assistantMsg.streaming = false
        assistantMsg.status = 'STOPPED'
        return
      }
      flushStreamQueues(assistantMsg)
      const message =
        error instanceof ApiError
          ? error.message
          : error instanceof Error
            ? error.message
            : '连接 AI 服务失败，请稍后重试'
      console.error('AI 流式对话请求异常：', error)
      assistantMsg.streaming = false
      assistantMsg.status = 'FAILED'
      assistantMsg.errorMessage = message
      toastError(message)
    } finally {
      if (abortController === controller) {
        flushStreamQueues(assistantMsg)
        abortController = null
        activeStreamTarget = null
      }
      isStreaming.value = false
      streamPhase.value = 'idle'
      assistantMsg.streaming = false
    }
  }

  /**
   * 重新生成指定助手消息，自动回溯其紧邻的前一条用户提问文本。
   *
   * @param assistantMessageId 待重新生成的助手消息 ID
   */
  async function regenerateMessage(assistantMessageId: string): Promise<void> {
    if (isStreaming.value) return
    const idx = messages.value.findIndex((item) => item.id === assistantMessageId)
    if (idx < 0) return
    let question = ''
    for (let i = idx - 1; i >= 0; i -= 1) {
      const candidate = messages.value[i]
      if (candidate?.role === 'USER' && candidate.content.trim()) {
        question = candidate.content
        break
      }
    }
    if (!question) {
      toastError('未找到对应的原始提问，无法重新生成')
      return
    }
    await sendMessage(question, assistantMessageId)
  }

  /** 退出登录时清理所有 AI 会话、消息与元信息缓存 */
  function resetAll(): void {
    stopStreaming()
    for (const aborter of inlineSummaryAborters.values()) {
      aborter.abort()
    }
    inlineSummaryAborters.clear()
    inlineSummaries.value = {}
    pendingQuote.value = null
    meta.value = createEmptyMeta()
    metaLoaded.value = false
    currentDoc.value = null
    editorActive.value = false
    viewMode.value = 'closed'
    historyPanelOpen.value = false
    sessions.value = []
    activeSessionId.value = null
    messages.value = []
    draftScopeType.value = 'ALL'
  }

  return {
    meta,
    metaLoaded,
    metaLoading,
    currentDoc,
    editorActive,
    viewMode,
    dockWidth,
    isResizingDock,
    drawerOpen,
    isDockedOpen,
    wideMode,
    historyPanelOpen,
    modalSidebarCollapsed,
    pendingQuote,
    composerFocusSeq,
    inlineSummaries,
    sessions,
    sessionsLoading,
    activeSessionId,
    activeSession,
    messages,
    messagesLoading,
    effectiveScopeType,
    effectiveDocTitle,
    selectedModelId,
    selectedModel,
    docMismatchNotice,
    isStreaming,
    streamPhase,
    fetchMeta,
    setCurrentDoc,
    setEditorActive,
    setViewMode,
    toggleDrawer,
    setDrawerOpen,
    toggleWideMode,
    setDockWidth,
    setResizingDock,
    toggleModalSidebar,
    setPendingQuote,
    requestComposerFocus,
    triggerContextualAsk,
    getInlineSummary,
    setInlineSummaryExpanded,
    stopInlineSummary,
    generateInlineSummary,
    continueSummaryInSidebar,
    toggleHistoryPanel,
    fetchSessions,
    startNewChat,
    selectSession,
    renameSession,
    removeSession,
    switchScope,
    selectModel,
    sendMessage,
    regenerateMessage,
    stopStreaming,
    resetAll,
  }
})
