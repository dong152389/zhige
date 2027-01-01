<script setup lang="ts">
/**
 * 门户 AI 双态对话工作台组件。
 * 支持两种无缝切换的交互形态：
 * 1) 右侧并排停靠分栏（`docked`）：桌面端与正文并排共存不遮挡阅读，左边缘支持拖拽调宽与双击重置；
 * 2) 居中双栏聚焦视图（`modal`）：左侧常驻可折叠历史会话栏 + 右侧宽敞主对话流，适合多轮深度全库检索。
 * 完整支持划词引用附带卡、范围切换、模型选择、流式思考与步骤展示、去重引用胶囊及一键跳转停靠。
 */
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { NPopconfirm, NSelect, type SelectOption } from 'naive-ui'
import {
  AlertTriangle,
  ArrowDown,
  ArrowUp,
  ArrowUpRight,
  BookOpen,
  Brain,
  Check,
  ChevronDown,
  Copy,
  FileText,
  Globe,
  History,
  Library,
  Loader2,
  Maximize2,
  PanelLeftClose,
  PanelLeftOpen,
  PanelRight,
  Pencil,
  Plus,
  Quote,
  RefreshCw,
  Search,
  Settings,
  Square,
  Trash2,
  X,
} from 'lucide-vue-next'
import AiMarkdownMessage from '@/components/ai/AiMarkdownMessage.vue'
import { DEFAULT_AI_DOCK_WIDTH, useAiStore } from '@/stores/ai'
import { useAuthStore } from '@/stores/auth'
import type { AiCitation, AiMessage, AiSession } from '@/types/ai'
import { toastSuccess } from '@/utils/feedback'
import { formatRelativeTime, isSafeExternalUrl } from '@/utils/format'

const router = useRouter()
const aiStore = useAiStore()
const authStore = useAuthStore()

const scrollContainerRef = ref<HTMLElement | null>(null)
const inputRef = ref<HTMLTextAreaElement | null>(null)
const draftInput = ref('')
const historyKeyword = ref('')
const renamingSessionId = ref<string | null>(null)
const renamingTitle = ref('')
const copiedMessageId = ref<string | null>(null)

/** 每条消息的工具步骤展开态字典（默认执行中展开，完成后自动收拢） */
const expandedStepsMap = reactive<Record<string, boolean>>({})
/** 每条消息的思考过程展开态字典（正式回答开始前默认展开，之后自动收拢） */
const expandedReasoningMap = reactive<Record<string, boolean>>({})
/** 用户是否主动滚动离开底部（避免流式输出时强制抢夺滚动条） */
const userScrolledUp = ref(false)

/** 是否处于居中双栏聚焦视图 */
const isModalMode = computed(() => aiStore.viewMode === 'modal')
/** 是否处于右侧并排停靠分栏视图 */
const isDockedMode = computed(() => aiStore.viewMode === 'docked')

/** 是否已配置至少一个可用的 Chat 模型 */
const hasAvailableChatModel = computed(
  () => aiStore.meta.hasDefaultChatModel || aiStore.meta.chatModels.length > 0,
)

/** 是否允许提交当前输入（有输入文本或已附带划词引用） */
const canSubmit = computed(
  () =>
    hasAvailableChatModel.value &&
    !aiStore.isStreaming &&
    Boolean(draftInput.value.trim() || aiStore.pendingQuote?.text.trim()),
)

/** 停靠态下的动态内联样式（同步实时拖拽宽度） */
const workspaceInlineStyle = computed<Record<string, string>>(() => {
  const style: Record<string, string> = {}
  if (isDockedMode.value) {
    style['--zg-ai-dock-width'] = `${aiStore.dockWidth}px`
  }
  return style
})

/** 模型切换下拉选项 */
const modelSelectOptions = computed<SelectOption[]>(() =>
  aiStore.meta.chatModels.map((item) => ({
    label: item.name,
    value: item.id,
    modelName: item.modelName,
    supportsReasoning: item.supportsReasoning,
  })),
)

/** 过滤后的历史会话列表 */
const filteredSessions = computed<AiSession[]>(() => {
  const kw = historyKeyword.value.trim().toLowerCase()
  if (!kw) return aiStore.sessions
  return aiStore.sessions.filter(
    (item) =>
      item.title.toLowerCase().includes(kw) ||
      (item.docTitle ?? '').toLowerCase().includes(kw),
  )
})

/** 当前作用域下的 3 个快捷提问建议 */
const quickPrompts = computed<string[]>(() => {
  if (aiStore.effectiveScopeType === 'DOC') {
    return [
      '总结本文核心要点与关键结论',
      '梳理本文的知识脉络与重点概念',
      '基于本文延伸出 3 个值得深入思考的问题',
    ]
  }
  return [
    '知识库里有哪些核心技术专题？',
    '帮我快速汇总近期笔记中的最佳实践',
    '如何系统性地学习本知识库内容？',
  ]
})

/**
 * 渲染消息流滚到底部，若用户正在向上回看历史内容则不打断。
 *
 * @param force 是否忽略滚动锁定强制贴底
 */
function scrollToBottom(force = false): void {
  if (!force && userScrolledUp.value) return
  void nextTick(() => {
    const el = scrollContainerRef.value
    if (!el) return
    el.scrollTop = el.scrollHeight
  })
}

/** 监听消息流滚动事件，判断用户是否主动向上翻阅。 */
function handleScroll(): void {
  const el = scrollContainerRef.value
  if (!el) return
  const distanceFromBottom = el.scrollHeight - el.scrollTop - el.clientHeight
  userScrolledUp.value = distanceFromBottom > 96
}

/** 根据输入文本自适应调整底部文本框高度。 */
function resizeTextarea(): void {
  const el = inputRef.value
  if (!el) return
  el.style.height = 'auto'
  el.style.height = `${Math.min(el.scrollHeight, 150)}px`
}

/**
 * 将用户选中的正文片段格式化为标准 Markdown 引用块并与提问正文拼接。
 *
 * @param quoteText 划选原文
 * @param question 用户输入的追问内容
 * @returns 组装后的完整提问文本
 */
function composePromptWithQuote(quoteText: string, question: string): string {
  const normalizedQuote = quoteText
    .trim()
    .split(/\r?\n/)
    .map((line) => `> ${line}`)
    .join('\n')
  const userQuestion = question.trim() || '请结合本文上下文，用清晰易懂的方式解释上面这段内容。'
  return `${normalizedQuote}\n\n${userQuestion}`
}

/**
 * 提交输入框问题或快捷提问指令（若附带了划词引用则自动合并并清空引用标签）。
 *
 * @param presetText 可选预设快捷提问文本；省略时取输入框内容
 */
async function handleSend(presetText?: string): Promise<void> {
  if (aiStore.isStreaming || !hasAvailableChatModel.value) return

  let finalContent = ''
  if (presetText) {
    finalContent = presetText.trim()
  } else {
    const typed = draftInput.value.trim()
    const quote = aiStore.pendingQuote?.text.trim() ?? ''
    if (!typed && !quote) return
    finalContent = quote ? composePromptWithQuote(quote, typed) : typed
    draftInput.value = ''
    aiStore.setPendingQuote(null)
    void nextTick(() => resizeTextarea())
  }

  if (!finalContent) return
  userScrolledUp.value = false
  scrollToBottom(true)
  await aiStore.sendMessage(finalContent)
}

/**
 * 处理输入框按键事件：Enter 直接发送，Shift+Enter 换行。
 *
 * @param event 原生键盘事件
 */
function handleInputKeydown(event: KeyboardEvent): void {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault()
    void handleSend()
  }
}

/**
 * 获取消息稳定的前端键值（用于 Vue 渲染键与折叠状态映射，防止流结束替换真实 ID 时状态丢失）。
 *
 * @param msg 目标消息对象
 * @returns 稳定键值字符串
 */
function getMsgKey(msg: AiMessage): string {
  return msg.clientKey || msg.id
}

/**
 * 判断某条消息的工具步骤条是否应处于展开态。
 *
 * @param msg 目标助手消息
 * @returns 展开返回 true，收拢返回 false
 */
function isStepsExpanded(msg: AiMessage): boolean {
  const explicit = expandedStepsMap[getMsgKey(msg)]
  if (explicit !== undefined) return explicit
  return Boolean(msg.streaming && msg.toolSteps.some((step) => step.status === 'RUNNING'))
}

/**
 * 切换指定消息工具步骤条的展开与收拢状态。
 *
 * @param msg 目标助手消息
 */
function toggleSteps(msg: AiMessage): void {
  const key = getMsgKey(msg)
  expandedStepsMap[key] = !isStepsExpanded(msg)
}

/**
 * 判断某条消息的推理「思考过程」面板是否应处于展开态。
 *
 * @param msg 目标助手消息
 * @returns 思考阶段或用户手动展开时返回 true
 */
function isReasoningExpanded(msg: AiMessage): boolean {
  const explicit = expandedReasoningMap[getMsgKey(msg)]
  if (explicit !== undefined) return explicit
  return Boolean(msg.streaming && !msg.content)
}

/**
 * 切换指定消息思考过程面板的展开与收起状态。
 *
 * @param msg 目标助手消息
 */
function toggleReasoning(msg: AiMessage): void {
  const key = getMsgKey(msg)
  expandedReasoningMap[key] = !isReasoningExpanded(msg)
}

/**
 * 返回流式等待阶段的中文实时状态提示文案。
 *
 * @param msg 当前流式助手消息
 * @returns 实时阶段描述
 */
function getStreamingStatusLabel(msg: AiMessage): string {
  const runningStep = msg.toolSteps.find((step) => step.status === 'RUNNING')
  if (runningStep) {
    return `${runningStep.label}…`
  }
  if (aiStore.streamPhase === 'thinking' || (msg.reasoningContent && !msg.content)) {
    return '深度思考中…'
  }
  if (msg.content) {
    return '正在流式生成回答…'
  }
  if (msg.toolSteps.length > 0) {
    return '检索完成，正在组织回答…'
  }
  return '正在连接模型并组织回答…'
}

/**
 * 判断单条引用是否属于 Tavily 联网检索返回的外部网页来源。
 *
 * @param cite 引用条目
 * @returns 外部网页引用返回 true
 */
function isWebCitation(cite: AiCitation): boolean {
  return cite.sourceType === 'WEB' || (!cite.docId && Boolean(cite.url))
}

/**
 * 将消息引用按来源类型去重汇总：站内笔记按文章去重（保留相关性最高或带有效章节锚点的条目），
 * 联网网页按 URL 去重，保持参考来源条简洁直观。
 *
 * @param citations 原始引用来源列表
 * @returns 去重后的精简引用数组
 */
function getUniqueCitations(citations: AiCitation[]): AiCitation[] {
  if (!citations || citations.length === 0) return []
  const map = new Map<string, AiCitation>()
  for (const item of citations) {
    if (isWebCitation(item)) {
      const cleanUrl = (item.url ?? '').trim()
      if (!cleanUrl || !isSafeExternalUrl(cleanUrl)) continue
      const webKey = `WEB:${cleanUrl}`
      if (!map.has(webKey)) {
        map.set(webKey, item)
      }
      continue
    }
    const key = item.docId || item.docSlug || item.docTitle
    if (!key) continue
    const noteKey = `NOTE:${key}`
    const prev = map.get(noteKey)
    if (!prev) {
      map.set(noteKey, item)
      continue
    }
    const prevScore = typeof prev.score === 'number' && Number.isFinite(prev.score) ? prev.score : -1
    const nextScore = typeof item.score === 'number' && Number.isFinite(item.score) ? item.score : -1
    if (nextScore > prevScore || (nextScore === prevScore && !prev.headingId && item.headingId)) {
      map.set(noteKey, item)
    }
  }
  return Array.from(map.values())
}

/**
 * 格式化引用胶囊悬浮提示：站内笔记展示标题与章节路径，联网网页展示标题与完整链接。
 *
 * @param cite 引用条目
 * @returns 提示文案
 */
function formatCitationTooltip(cite: AiCitation): string {
  if (isWebCitation(cite)) {
    return cite.url ? `${cite.docTitle} · ${cite.url}` : cite.docTitle
  }
  if (cite.headingPath && cite.headingPath !== cite.docTitle) {
    return `${cite.docTitle} · ${cite.headingPath}`
  }
  return cite.docTitle
}

/**
 * 点击引用来源胶囊后的导航行为：
 * 联网网页来源在新标签页打开外链；站内笔记来源通过 Vue Router 平滑跳转到目标文章及章节锚点，
 * 若当前处于居中聚焦弹窗态则自动切换为右侧并排停靠态方便对照阅读。
 *
 * @param citation 被点击的引用来源项
 */
async function handleOpenCitation(citation: AiCitation): Promise<void> {
  if (isWebCitation(citation)) {
    const targetUrl = (citation.url ?? '').trim()
    if (targetUrl && isSafeExternalUrl(targetUrl)) {
      window.open(targetUrl, '_blank', 'noopener,noreferrer')
    }
    return
  }
  if (!citation.docSlug) return
  const targetPath = `/notes/${encodeURIComponent(citation.docSlug)}`
  if (isModalMode.value) {
    aiStore.setViewMode(window.innerWidth >= 1024 ? 'docked' : 'closed')
  }
  if (citation.headingId) {
    await router.push({ path: targetPath, hash: `#${citation.headingId}` })
  } else {
    await router.push(targetPath)
  }
}

/**
 * 汇总某条助手消息的工具步骤完成态简述文案（自动区分站内检索与联网搜索）。
 *
 * @param msg 目标助手消息
 * @returns 步骤折叠条主标题文案
 */
function getToolStepsSummary(msg: AiMessage): string {
  const running = msg.toolSteps.find((step) => step.status === 'RUNNING')
  if (running) return running.label
  const hasWeb = msg.toolSteps.some((step) => step.toolName === 'web_search')
  const hasKb = msg.toolSteps.some((step) => step.toolName !== 'web_search')
  if (hasWeb && hasKb) {
    return `已完成 ${msg.toolSteps.length} 步知识库与联网检索`
  }
  if (hasWeb) {
    return `已完成 ${msg.toolSteps.length} 步联网搜索`
  }
  return `已完成 ${msg.toolSteps.length} 步知识库检索`
}

/**
 * 复制助手回答原文至剪贴板并展示短暂的成功图标反馈。
 *
 * @param msg 目标助手消息
 */
async function handleCopyAnswer(msg: AiMessage): Promise<void> {
  if (!msg.content) return
  try {
    if (navigator.clipboard && typeof navigator.clipboard.writeText === 'function') {
      await navigator.clipboard.writeText(msg.content)
    } else {
      const textarea = document.createElement('textarea')
      textarea.value = msg.content
      textarea.style.position = 'fixed'
      textarea.style.opacity = '0'
      document.body.appendChild(textarea)
      textarea.select()
      document.execCommand('copy')
      document.body.removeChild(textarea)
    }
    copiedMessageId.value = msg.id
    toastSuccess('回答已复制')
    window.setTimeout(() => {
      if (copiedMessageId.value === msg.id) {
        copiedMessageId.value = null
      }
    }, 1800)
  } catch (error: unknown) {
    console.warn('复制 AI 回答失败：', error)
  }
}

/**
 * 开启某条历史会话的内联重命名输入态。
 *
 * @param session 目标历史会话
 */
function beginRename(session: AiSession): void {
  renamingSessionId.value = session.id
  renamingTitle.value = session.title
}

/** 取消历史会话重命名。 */
function cancelRename(): void {
  renamingSessionId.value = null
  renamingTitle.value = ''
}

/**
 * 提交历史会话重命名请求。
 *
 * @param sessionId 目标会话 ID
 */
async function confirmRename(sessionId: string): Promise<void> {
  const ok = await aiStore.renameSession(sessionId, renamingTitle.value)
  if (ok) {
    cancelRename()
  }
}

/** 管理员前往 AI 与知识库管理页面并收起工作台。 */
async function goToAiAdmin(): Promise<void> {
  aiStore.setViewMode('closed')
  await router.push('/admin/ai')
}

/**
 * 开始拖拽右侧停靠分栏左边缘以实时调整分栏宽度。
 *
 * @param event 原生鼠标按下事件
 */
function handleResizePointerDown(event: PointerEvent): void {
  if (!isDockedMode.value || window.innerWidth < 1024) return
  event.preventDefault()
  aiStore.setResizingDock(true)
  document.body.style.cursor = 'col-resize'

  const onMove = (moveEvent: PointerEvent) => {
    const nextWidth = window.innerWidth - moveEvent.clientX
    aiStore.setDockWidth(nextWidth, false)
  }

  const onUp = () => {
    aiStore.setResizingDock(false)
    aiStore.setDockWidth(aiStore.dockWidth, true)
    document.body.style.cursor = ''
    window.removeEventListener('pointermove', onMove)
    window.removeEventListener('pointerup', onUp)
    window.removeEventListener('pointercancel', onUp)
  }

  window.addEventListener('pointermove', onMove)
  window.addEventListener('pointerup', onUp)
  window.addEventListener('pointercancel', onUp)
}

/** 双击左边缘分隔条时恢复右侧停靠分栏默认宽度。 */
function handleResizeDoubleClick(): void {
  aiStore.setDockWidth(DEFAULT_AI_DOCK_WIDTH, true)
}

/**
 * 监听全局键盘事件：按下 Escape 时优先退出重命名或历史抽屉，再从聚焦弹窗退回或关闭工作台。
 *
 * @param event 原生键盘事件
 */
function handleGlobalKeydown(event: KeyboardEvent): void {
  if (event.key !== 'Escape' || aiStore.viewMode === 'closed') return
  if (renamingSessionId.value) {
    cancelRename()
    return
  }
  if (isDockedMode.value && aiStore.historyPanelOpen) {
    aiStore.toggleHistoryPanel(false)
    return
  }
  if (isModalMode.value) {
    aiStore.setViewMode('docked')
    return
  }
  aiStore.setViewMode('closed')
}

/**
 * 格式化消息 Token 用量展示文本。
 *
 * @param total Total Token 数
 * @returns 带千分位分隔的简洁文本
 */
function formatTokens(total: number): string {
  if (!total || total <= 0) return ''
  return `${total.toLocaleString('zh-CN')} tokens`
}

/**
 * 切换问答范围胶囊时更新作用域并聚焦输入框。
 *
 * @param scope 目标作用域
 */
function handleScopeClick(scope: 'DOC' | 'ALL'): void {
  aiStore.switchScope(scope)
  void nextTick(() => inputRef.value?.focus())
}

watch(
  () => aiStore.messages,
  () => {
    scrollToBottom(false)
  },
  { deep: true },
)

watch(
  () => aiStore.viewMode,
  (mode) => {
    if (mode !== 'closed') {
      void nextTick(() => {
        scrollToBottom(true)
        inputRef.value?.focus()
      })
    }
  },
)

watch(
  () => aiStore.composerFocusSeq,
  () => {
    void nextTick(() => {
      inputRef.value?.focus()
      resizeTextarea()
    })
  },
)

watch(draftInput, () => {
  void nextTick(() => resizeTextarea())
})

onMounted(() => {
  document.addEventListener('keydown', handleGlobalKeydown)
})

onBeforeUnmount(() => {
  aiStore.setResizingDock(false)
  document.body.style.cursor = ''
  document.removeEventListener('keydown', handleGlobalKeydown)
})
</script>

<template>
  <Teleport to="body">
    <!-- 遮罩层：居中聚焦弹窗始终显示；右侧停靠模式仅在移动端（< lg）显示，桌面端完全无遮罩 -->
    <Transition name="ai-fade">
      <div
        v-if="aiStore.viewMode !== 'closed'"
        class="ai-backdrop"
        :class="isModalMode ? 'is-modal' : 'lg:hidden'"
        aria-hidden="true"
        @click="aiStore.setViewMode(isModalMode ? 'docked' : 'closed')"
      />
    </Transition>

    <!-- 双态 AI 工作台容器：docked（右侧并排停靠分栏） / modal（居中双栏聚焦对话） -->
    <Transition :name="isModalMode ? 'ai-modal-pop' : 'ai-dock-slide'">
      <aside
        v-if="aiStore.viewMode !== 'closed'"
        class="ai-workspace"
        :class="{
          'is-docked': isDockedMode,
          'is-modal': isModalMode,
          'is-resizing': aiStore.isResizingDock,
        }"
        :style="workspaceInlineStyle"
        role="dialog"
        :aria-modal="isModalMode ? 'true' : 'false'"
        aria-label="知阁 AI 知识库工作台"
      >
        <!-- 停靠模式桌面端左边缘拖拽调宽分隔条（双击重置默认宽度） -->
        <div
          v-if="isDockedMode"
          class="ai-resize-handle hidden lg:block"
          title="拖拽调整分栏宽度，双击恢复默认"
          aria-hidden="true"
          @pointerdown="handleResizePointerDown"
          @dblclick="handleResizeDoubleClick"
        />

        <!-- 聚焦弹窗模式：左侧常驻可折叠历史会话栏 -->
        <aside
          v-if="isModalMode && !aiStore.modalSidebarCollapsed"
          class="ai-modal-sidebar hidden md:flex"
          aria-label="历史对话列表"
        >
          <div class="ai-modal-sidebar-head">
            <button
              type="button"
              class="ai-new-chat-btn"
              @click="aiStore.startNewChat()"
            >
              <Plus :size="14.5" />
              <span>新建对话</span>
            </button>
          </div>

          <div class="px-2.5 pt-2">
            <div class="ai-history-search">
              <Search :size="13" class="shrink-0 text-ink-faint" />
              <input
                v-model="historyKeyword"
                type="text"
                placeholder="搜索历史会话…"
                class="ai-history-search-input"
              />
            </div>
          </div>

          <div class="ai-history-list">
            <div v-if="aiStore.sessionsLoading && aiStore.sessions.length === 0" class="py-12 text-center text-[12px] text-ink-muted">
              <Loader2 :size="15" class="mx-auto mb-2 animate-spin text-accent-text" />
              正在加载历史会话…
            </div>

            <div v-else-if="filteredSessions.length === 0" class="py-12 text-center text-[12px] text-ink-muted">
              {{ historyKeyword.trim() ? '未找到匹配会话' : '暂无历史对话' }}
            </div>

            <div
              v-for="session in filteredSessions"
              :key="`modal-${session.id}`"
              class="ai-session-item group"
              :class="{ 'is-active': aiStore.activeSessionId === session.id }"
              @click="renamingSessionId === session.id ? undefined : aiStore.selectSession(session.id)"
            >
              <div v-if="renamingSessionId === session.id" class="flex w-full items-center gap-1" @click.stop>
                <input
                  v-model="renamingTitle"
                  type="text"
                  maxlength="80"
                  class="ai-rename-input"
                  @keyup.enter="confirmRename(session.id)"
                  @keyup.esc="cancelRename"
                />
                <button
                  type="button"
                  class="ai-mini-action"
                  aria-label="确认重命名"
                  @click="confirmRename(session.id)"
                >
                  <Check :size="13" />
                </button>
                <button
                  type="button"
                  class="ai-mini-action"
                  aria-label="取消重命名"
                  @click="cancelRename"
                >
                  <X :size="13" />
                </button>
              </div>

              <template v-else>
                <div class="min-w-0 flex-1">
                  <div class="truncate text-[12.5px] font-medium text-ink-primary">
                    {{ session.title || '新对话' }}
                  </div>
                  <div class="mt-1 flex items-center gap-1.5 text-[10.5px] text-ink-muted">
                    <span class="ai-session-scope-badge" :class="session.scopeType === 'ALL' ? 'is-all' : 'is-doc'">
                      {{ session.scopeType === 'ALL' ? '全库' : `《${session.docTitle || '单篇'}》` }}
                    </span>
                    <span class="shrink-0 text-ink-faint">
                      {{ formatRelativeTime(session.lastMessageAt) }}
                    </span>
                  </div>
                </div>

                <div class="flex shrink-0 items-center gap-0.5 opacity-0 transition-opacity group-hover:opacity-100" @click.stop>
                  <button
                    type="button"
                    class="ai-mini-action"
                    title="重命名"
                    aria-label="重命名会话"
                    @click="beginRename(session)"
                  >
                    <Pencil :size="12" />
                  </button>
                  <NPopconfirm
                    positive-text="删除"
                    negative-text="取消"
                    @positive-click="aiStore.removeSession(session.id)"
                  >
                    <template #trigger>
                      <button
                        type="button"
                        class="ai-mini-action is-danger"
                        title="删除会话"
                        aria-label="删除会话"
                      >
                        <Trash2 :size="12" />
                      </button>
                    </template>
                    确定删除该会话及全部对话记录吗？
                  </NPopconfirm>
                </div>
              </template>
            </div>
          </div>
        </aside>

        <!-- 主对话区列（停靠模式下独占全宽，聚焦模式下位于右侧主栏） -->
        <div class="ai-main-stage">
          <!-- 极简单行顶栏 -->
          <header class="ai-workspace-header">
            <div class="flex min-w-0 items-center gap-1.5">
              <!-- 聚焦模式桌面端：折叠/展开左侧常驻历史栏 -->
              <button
                v-if="isModalMode"
                type="button"
                class="ai-icon-btn hidden md:inline-flex"
                :title="aiStore.modalSidebarCollapsed ? '展开历史会话栏' : '收起历史会话栏'"
                :aria-label="aiStore.modalSidebarCollapsed ? '展开历史会话栏' : '收起历史会话栏'"
                @click="aiStore.toggleModalSidebar()"
              >
                <PanelLeftOpen v-if="aiStore.modalSidebarCollapsed" :size="15.5" />
                <PanelLeftClose v-else :size="15.5" />
              </button>

              <!-- 停靠模式或聚焦模式窄屏：切换覆盖式历史会话列表 -->
              <button
                type="button"
                class="ai-icon-btn"
                :class="[
                  { 'is-active': aiStore.historyPanelOpen },
                  isModalMode ? 'md:hidden' : '',
                ]"
                title="历史会话"
                aria-label="切换历史会话面板"
                @click="aiStore.toggleHistoryPanel()"
              >
                <History :size="15.5" />
              </button>

              <div class="ml-0.5 flex min-w-0 items-center gap-2">
                <span class="shrink-0 text-[13.5px] font-semibold tracking-tight text-ink-primary">
                  知阁 AI
                </span>
                <span
                  v-if="aiStore.activeSession?.title"
                  class="truncate text-[12px] text-ink-muted"
                  :title="aiStore.activeSession.title"
                >
                  / {{ aiStore.activeSession.title }}
                </span>
              </div>
            </div>

            <div class="flex shrink-0 items-center gap-1">
              <button
                type="button"
                class="ai-icon-btn"
                title="新建对话"
                aria-label="新建对话"
                @click="aiStore.startNewChat()"
              >
                <Plus :size="16" />
              </button>

              <!-- 双态切换：右侧并排停靠 ↔ 居中双栏聚焦 -->
              <button
                type="button"
                class="ai-mode-switch-btn hidden sm:inline-flex"
                :title="isModalMode ? '停靠到右侧与正文并排阅读' : '展开为居中双栏聚焦对话'"
                :aria-label="isModalMode ? '停靠到右侧分栏' : '展开为居中双栏聚焦对话'"
                @click="aiStore.toggleWideMode()"
              >
                <PanelRight v-if="isModalMode" :size="14" />
                <Maximize2 v-else :size="13.5" />
                <span v-if="isModalMode" class="text-[11.5px]">停靠右侧</span>
              </button>

              <button
                type="button"
                class="ai-icon-btn"
                title="收起工作台 (Esc)"
                aria-label="关闭知阁 AI 工作台"
                @click="aiStore.setViewMode('closed')"
              >
                <X :size="16" />
              </button>
            </div>
          </header>

          <!-- 跨文档温和提示条（正在讨论 A 时用户切到 B，保持分栏展开且不打断对话） -->
          <Transition name="ai-fade">
            <div v-if="aiStore.docMismatchNotice" class="ai-mismatch-banner">
              <div class="ai-column-inner flex flex-wrap items-center justify-between gap-2">
                <div class="min-w-0 text-[12px] leading-[1.5] text-ink-secondary">
                  当前会话基于
                  <span class="font-medium text-ink-primary">
                    《{{ aiStore.docMismatchNotice.sessionDocTitle }}》
                  </span>
                </div>
                <div class="flex flex-wrap items-center gap-1.5">
                  <button
                    type="button"
                    class="ai-banner-btn is-primary"
                    @click="aiStore.startNewChat('DOC')"
                  >
                    切到《{{ aiStore.docMismatchNotice.currentDoc.title.slice(0, 10) }}{{ aiStore.docMismatchNotice.currentDoc.title.length > 10 ? '…' : '' }}》
                  </button>
                  <button
                    type="button"
                    class="ai-banner-btn"
                    @click="aiStore.startNewChat('ALL')"
                  >
                    切为全库
                  </button>
                </div>
              </div>
            </div>
          </Transition>

          <!-- 主体容器：消息流 + 停靠态可展开的历史会话覆盖层 -->
          <div class="relative flex min-h-0 flex-1 flex-col overflow-hidden">
            <Transition name="ai-history-fade">
              <div v-if="aiStore.historyPanelOpen" class="ai-history-panel">
                <div class="ai-history-head">
                  <div class="ai-history-search">
                    <Search :size="13.5" class="shrink-0 text-ink-faint" />
                    <input
                      v-model="historyKeyword"
                      type="text"
                      placeholder="搜索历史会话或关联文章…"
                      class="ai-history-search-input"
                    />
                  </div>
                  <button
                    type="button"
                    class="ai-icon-btn"
                    aria-label="收起历史面板"
                    @click="aiStore.toggleHistoryPanel(false)"
                  >
                    <X :size="15" />
                  </button>
                </div>

                <div class="ai-history-list">
                  <div v-if="aiStore.sessionsLoading && aiStore.sessions.length === 0" class="py-12 text-center text-[12.5px] text-ink-muted">
                    <Loader2 :size="16" class="mx-auto mb-2 animate-spin text-accent-text" />
                    正在加载历史会话…
                  </div>

                  <div v-else-if="filteredSessions.length === 0" class="py-12 text-center text-[12.5px] text-ink-muted">
                    {{ historyKeyword.trim() ? '未找到匹配的历史会话' : '暂无历史对话记录' }}
                  </div>

                  <div
                    v-for="session in filteredSessions"
                    :key="`dock-${session.id}`"
                    class="ai-session-item group"
                    :class="{ 'is-active': aiStore.activeSessionId === session.id }"
                    @click="renamingSessionId === session.id ? undefined : aiStore.selectSession(session.id)"
                  >
                    <div v-if="renamingSessionId === session.id" class="flex w-full items-center gap-1.5" @click.stop>
                      <input
                        v-model="renamingTitle"
                        type="text"
                        maxlength="80"
                        class="ai-rename-input"
                        @keyup.enter="confirmRename(session.id)"
                        @keyup.esc="cancelRename"
                      />
                      <button
                        type="button"
                        class="ai-icon-btn is-active"
                        aria-label="确认重命名"
                        @click="confirmRename(session.id)"
                      >
                        <Check :size="14" />
                      </button>
                      <button
                        type="button"
                        class="ai-icon-btn"
                        aria-label="取消重命名"
                        @click="cancelRename"
                      >
                        <X :size="14" />
                      </button>
                    </div>

                    <template v-else>
                      <div class="min-w-0 flex-1">
                        <div class="truncate text-[13px] font-medium text-ink-primary">
                          {{ session.title || '新对话' }}
                        </div>
                        <div class="mt-1 flex flex-wrap items-center gap-1.5 text-[11px] text-ink-muted">
                          <span class="ai-session-scope-badge" :class="session.scopeType === 'ALL' ? 'is-all' : 'is-doc'">
                            {{ session.scopeType === 'ALL' ? '全库' : `《${session.docTitle || '单篇'}》` }}
                          </span>
                          <span class="shrink-0 text-ink-faint">
                            {{ formatRelativeTime(session.lastMessageAt) }}
                          </span>
                        </div>
                      </div>

                      <div class="flex shrink-0 items-center gap-0.5 opacity-100 transition-opacity sm:opacity-0 sm:group-hover:opacity-100" @click.stop>
                        <button
                          type="button"
                          class="ai-mini-action"
                          title="重命名"
                          aria-label="重命名会话"
                          @click="beginRename(session)"
                        >
                          <Pencil :size="12.5" />
                        </button>
                        <NPopconfirm
                          positive-text="删除"
                          negative-text="取消"
                          @positive-click="aiStore.removeSession(session.id)"
                        >
                          <template #trigger>
                            <button
                              type="button"
                              class="ai-mini-action is-danger"
                              title="删除会话"
                              aria-label="删除会话"
                            >
                              <Trash2 :size="12.5" />
                            </button>
                          </template>
                          确定删除该会话及全部对话记录吗？
                        </NPopconfirm>
                      </div>
                    </template>
                  </div>
                </div>
              </div>
            </Transition>

            <!-- 消息流滚动区 -->
            <div
              ref="scrollContainerRef"
              class="ai-messages-scroll"
              @scroll="handleScroll"
            >
              <!-- 未配置默认 Chat 模型引导 -->
              <div v-if="!hasAvailableChatModel" class="ai-unconfigured-card">
                <span class="ai-unconfigured-icon">
                  <AlertTriangle :size="20" />
                </span>
                <h3 class="mt-3 text-[15px] font-semibold text-ink-primary">尚未配置对话模型</h3>
                <p class="mt-1.5 max-w-[280px] text-[12.5px] leading-[1.6] text-ink-muted">
                  {{
                    authStore.isAdmin
                      ? '请先在管理后台添加并启用至少一个对话模型（Chat）并设为默认主模型，即可开启知识库问答。'
                      : '管理员暂未配置可用的对话模型，请稍后再试或联系站点管理员。'
                  }}
                </p>
                <button
                  v-if="authStore.isAdmin"
                  type="button"
                  class="ai-admin-jump-btn mt-4"
                  @click="goToAiAdmin"
                >
                  <Settings :size="13.5" />
                  <span>前往 AI 与知识库配置</span>
                </button>
              </div>

              <!-- 历史消息加载中 -->
              <div v-else-if="aiStore.messagesLoading" class="flex h-full flex-col items-center justify-center gap-2 text-[13px] text-ink-muted">
                <Loader2 :size="18" class="animate-spin text-accent-text" />
                <span>正在恢复对话上下文…</span>
              </div>

              <!-- 空状态欢迎页与快捷提问 -->
              <div v-else-if="aiStore.messages.length === 0" class="ai-empty-state">
                <div class="ai-empty-inner">
                  <h3 class="ai-empty-title">
                    {{ aiStore.effectiveScopeType === 'DOC' ? '边读边问当前笔记' : '检索并探讨知识库' }}
                  </h3>
                  <p class="ai-empty-desc">
                    <template v-if="aiStore.effectiveScopeType === 'DOC' && aiStore.effectiveDocTitle">
                      正在与《<span class="font-medium text-ink-primary">{{ aiStore.effectiveDocTitle }}</span>》并排对照。可直接提问或在左侧划词追问{{ aiStore.meta.webSearchReady ? '，超出本文的内容将自动联网补充' : '' }}。
                    </template>
                    <template v-else>
                      {{
                        aiStore.meta.webSearchReady
                          ? '结合全站已发布笔记与实时联网搜索协同作答，回答附带原文与网页来源入口。'
                          : '跨全站已发布笔记语义检索与归纳，回答附带原文章节入口。'
                      }}
                    </template>
                  </p>

                  <div class="ai-prompt-list">
                    <button
                      v-for="prompt in quickPrompts"
                      :key="prompt"
                      type="button"
                      class="ai-quick-prompt"
                      @click="handleSend(prompt)"
                    >
                      <span class="min-w-0 flex-1 text-left">{{ prompt }}</span>
                      <ArrowUpRight :size="14" class="ai-quick-arrow shrink-0" />
                    </button>
                  </div>
                </div>
              </div>

              <!-- 正式消息列表 -->
              <div v-else class="ai-message-list ai-column-inner">
                <div
                  v-for="msg in aiStore.messages"
                  :key="getMsgKey(msg)"
                  class="ai-msg-row"
                  :class="msg.role === 'USER' ? 'is-user' : 'is-assistant'"
                >
                  <!-- 用户气泡 -->
                  <div v-if="msg.role === 'USER'" class="ai-user-bubble">
                    {{ msg.content }}
                  </div>

                  <!-- 助手消息体 -->
                  <div v-else class="ai-assistant-block">
                    <!-- Agent 工具调用步骤胶囊 -->
                    <div v-if="msg.toolSteps.length > 0" class="ai-steps-box">
                      <button
                        type="button"
                        class="ai-steps-trigger"
                        @click="toggleSteps(msg)"
                      >
                        <Loader2
                          v-if="msg.toolSteps.some((step) => step.status === 'RUNNING')"
                          :size="12.5"
                          class="animate-spin text-accent-text"
                        />
                        <BookOpen v-else :size="12.5" class="text-accent-text" />
                        <span class="truncate">
                          {{ getToolStepsSummary(msg) }}
                        </span>
                        <ChevronDown
                          :size="13"
                          class="ml-auto shrink-0 transition-transform"
                          :class="{ 'rotate-180': isStepsExpanded(msg) }"
                        />
                      </button>

                      <div v-show="isStepsExpanded(msg)" class="ai-steps-list">
                        <div
                          v-for="(step, idx) in msg.toolSteps"
                          :key="`${msg.id}-step-${idx}`"
                          class="ai-step-item"
                        >
                          <span
                            class="ai-step-dot"
                            :class="`is-${step.status.toLowerCase()}`"
                          />
                          <div class="min-w-0 flex-1">
                            <div class="text-[12px] font-medium text-ink-secondary">
                              {{ step.label }}
                            </div>
                            <div v-if="step.summary" class="mt-0.5 text-[11.5px] text-ink-muted">
                              {{ step.summary }}
                            </div>
                          </div>
                        </div>
                      </div>
                    </div>

                    <!-- 推理模型「思考过程」折叠面板 -->
                    <div v-if="msg.reasoningContent" class="ai-reasoning-box">
                      <button
                        type="button"
                        class="ai-reasoning-trigger"
                        @click="toggleReasoning(msg)"
                      >
                        <Brain
                          :size="12.5"
                          :class="msg.streaming && !msg.content ? 'animate-pulse text-accent-text' : 'text-ink-muted'"
                        />
                        <span>
                          {{ msg.streaming && !msg.content ? '深度思考中…' : '思考过程' }}
                        </span>
                        <ChevronDown
                          :size="13"
                          class="ml-auto shrink-0 transition-transform"
                          :class="{ 'rotate-180': isReasoningExpanded(msg) }"
                        />
                      </button>
                      <div v-show="isReasoningExpanded(msg)" class="ai-reasoning-content">
                        {{ msg.reasoningContent }}
                      </div>
                    </div>

                    <!-- 正文渲染（复用全站唯一渲染管线） -->
                    <div v-if="msg.content" class="ai-answer-body">
                      <AiMarkdownMessage :content="msg.content" :streaming="msg.streaming" />
                    </div>

                    <!-- 流式等待首字占位 -->
                    <div
                      v-if="msg.streaming && !msg.content"
                      class="ai-typing-indicator"
                    >
                      <span class="ai-typing-dot" />
                      <span class="ai-typing-dot" />
                      <span class="ai-typing-dot" />
                      <span class="ml-1 text-[12px] text-ink-muted">{{ getStreamingStatusLabel(msg) }}</span>
                    </div>

                    <!-- 流式正文输出过程中的轻态实时状态栏 -->
                    <div v-else-if="msg.streaming && msg.content" class="ai-streaming-status">
                      <Loader2 :size="11.5" class="animate-spin text-accent-text" />
                      <span>{{ getStreamingStatusLabel(msg) }}</span>
                    </div>

                    <!-- 失败状态提示 -->
                    <div v-if="msg.status === 'FAILED'" class="ai-error-notice">
                      <AlertTriangle :size="13.5" class="shrink-0" />
                      <span>{{ msg.errorMessage || '本次回答生成失败，可点击下方重新生成重试' }}</span>
                    </div>

                    <!-- 精简引用来源胶囊（站内笔记直达章节并自动停靠，联网网页新标签页打开） -->
                    <div v-if="getUniqueCitations(msg.citations).length > 0" class="ai-citations-section">
                      <div class="mb-1.5 flex items-center gap-1.5 text-[11px] font-medium text-ink-faint">
                        <BookOpen :size="11.5" />
                        <span>参考来源（{{ getUniqueCitations(msg.citations).length }}）</span>
                      </div>
                      <div class="flex flex-wrap gap-1.5">
                        <button
                          v-for="(cite, cIdx) in getUniqueCitations(msg.citations)"
                          :key="`${getMsgKey(msg)}-cite-${cite.docId || cite.url || cIdx}`"
                          type="button"
                          class="ai-citation-chip"
                          :class="{ 'is-web': isWebCitation(cite) }"
                          :title="formatCitationTooltip(cite)"
                          @click="handleOpenCitation(cite)"
                        >
                          <span v-if="isWebCitation(cite)" class="ai-citation-web-badge" aria-hidden="true">
                            <Globe :size="10.5" />
                          </span>
                          <span v-else class="ai-citation-index">{{ cIdx + 1 }}</span>
                          <span class="truncate">{{ cite.docTitle }}</span>
                          <ArrowUpRight v-if="isWebCitation(cite)" :size="11" class="shrink-0 opacity-60" />
                        </button>
                      </div>
                    </div>

                    <!-- 底部操作栏与轻量 Token 角标 -->
                    <div v-if="!msg.streaming" class="ai-msg-footer">
                      <div class="flex items-center gap-1">
                        <button
                          v-if="msg.content"
                          type="button"
                          class="ai-msg-action"
                          title="复制回答"
                          @click="handleCopyAnswer(msg)"
                        >
                          <Check v-if="copiedMessageId === msg.id" :size="12.5" class="text-accent-text" />
                          <Copy v-else :size="12.5" />
                          <span>{{ copiedMessageId === msg.id ? '已复制' : '复制' }}</span>
                        </button>
                        <button
                          type="button"
                          class="ai-msg-action"
                          :disabled="aiStore.isStreaming"
                          title="重新生成"
                          @click="aiStore.regenerateMessage(msg.id)"
                        >
                          <RefreshCw :size="12" />
                          <span>重新生成</span>
                        </button>
                        <span v-if="msg.status === 'STOPPED'" class="ml-1 rounded bg-muted px-1.5 py-0.5 text-[10.5px] text-ink-muted">
                          已停止
                        </span>
                      </div>

                      <div
                        v-if="msg.modelName || msg.totalTokens > 0"
                        class="zg-tabular flex min-w-0 items-center gap-1.5 truncate font-mono text-[10.5px] text-ink-faint"
                      >
                        <span v-if="msg.modelName" class="truncate">{{ msg.modelName }}</span>
                        <span v-if="msg.modelName && msg.totalTokens > 0" class="opacity-50">·</span>
                        <span v-if="msg.totalTokens > 0" class="shrink-0">{{ formatTokens(msg.totalTokens) }}</span>
                      </div>
                    </div>
                  </div>
                </div>
              </div>
            </div>

            <!-- 向上翻阅时的悬浮回到底部按钮 -->
            <Transition name="ai-fade">
              <button
                v-if="userScrolledUp && aiStore.messages.length > 0 && !aiStore.historyPanelOpen"
                type="button"
                class="ai-scroll-bottom-btn"
                title="回到底部"
                aria-label="回到底部查看最新回复"
                @click="
                  userScrolledUp = false;
                  scrollToBottom(true)
                "
              >
                <ArrowDown :size="14" />
                <span>{{ aiStore.isStreaming ? '查看最新生成' : '回到底部' }}</span>
              </button>
            </Transition>

            <!-- 底部一体化悬浮输入卡（含划词引用附带区 + 范围/模型/严格模式控制） -->
            <footer class="ai-input-footer">
              <div class="ai-column-inner">
                <div class="ai-composer-card">
                  <!-- 划词附带引用卡片 -->
                  <div v-if="aiStore.pendingQuote" class="ai-quote-chip">
                    <div class="flex min-w-0 flex-1 items-start gap-2">
                      <Quote :size="13" class="mt-0.5 shrink-0 text-accent-text" />
                      <div class="min-w-0 flex-1">
                        <div class="text-[11px] font-medium text-ink-muted">
                          {{ aiStore.pendingQuote.docTitle ? `引用自《${aiStore.pendingQuote.docTitle}》` : '已选中片段' }}
                        </div>
                        <p class="ai-quote-excerpt">
                          {{ aiStore.pendingQuote.text }}
                        </p>
                      </div>
                    </div>
                    <button
                      type="button"
                      class="ai-quote-clear"
                      title="移除选中片段"
                      aria-label="移除选中片段"
                      @click="aiStore.setPendingQuote(null)"
                    >
                      <X :size="13" />
                    </button>
                  </div>

                  <textarea
                    ref="inputRef"
                    v-model="draftInput"
                    rows="2"
                    :disabled="!hasAvailableChatModel"
                    :placeholder="
                      !hasAvailableChatModel
                        ? '暂未配置可用对话模型…'
                        : aiStore.pendingQuote
                          ? '针对这段引用输入你的问题，Enter 直接发送…'
                          : aiStore.effectiveScopeType === 'DOC'
                            ? '围绕当前文章提问，Enter 发送，Shift+Enter 换行'
                            : '向知阁知识库提问，Enter 发送，Shift+Enter 换行'
                    "
                    class="ai-textarea"
                    @keydown="handleInputKeydown"
                  />

                  <div class="ai-composer-toolbar">
                    <div class="ai-composer-controls">
                      <!-- 紧凑范围切换 -->
                      <div class="ai-scope-segment" role="group" aria-label="问答范围">
                        <button
                          type="button"
                          class="ai-scope-btn"
                          :class="{ 'is-active': aiStore.effectiveScopeType === 'DOC' }"
                          :disabled="!aiStore.currentDoc"
                          :title="aiStore.currentDoc ? `限定当前文章：${aiStore.currentDoc.title}` : '打开文章后可限定单篇问答'"
                          @click="handleScopeClick('DOC')"
                        >
                          <FileText :size="12" />
                          <span>本文</span>
                        </button>
                        <button
                          type="button"
                          class="ai-scope-btn"
                          :class="{ 'is-active': aiStore.effectiveScopeType === 'ALL' }"
                          title="在全部已发布知识库笔记中检索作答"
                          @click="handleScopeClick('ALL')"
                        >
                          <Library :size="12" />
                          <span>全库</span>
                        </button>
                      </div>

                      <!-- 无边框轻量化模型选择 -->
                      <div v-if="modelSelectOptions.length > 0" class="ai-model-select-wrap">
                        <NSelect
                          size="tiny"
                          :value="aiStore.selectedModelId"
                          :options="modelSelectOptions"
                          :consistent-menu-width="false"
                          placeholder="选择模型"
                          @update:value="(val: string) => aiStore.selectModel(val)"
                        />
                      </div>
                    </div>

                    <button
                      v-if="aiStore.isStreaming"
                      type="button"
                      class="ai-stop-btn"
                      title="停止生成"
                      aria-label="停止生成"
                      @click="aiStore.stopStreaming()"
                    >
                      <Square :size="11" fill="currentColor" />
                      <span>停止</span>
                    </button>
                    <button
                      v-else
                      type="button"
                      class="ai-send-btn"
                      :disabled="!canSubmit"
                      title="发送 (Enter)"
                      aria-label="发送提问"
                      @click="handleSend()"
                    >
                      <ArrowUp :size="15" :stroke-width="2.2" />
                    </button>
                  </div>
                </div>
              </div>
            </footer>
          </div>
        </div>
      </aside>
    </Transition>
  </Teleport>
</template>

<style scoped>
.ai-backdrop {
  position: fixed;
  inset: 0;
  z-index: 74;
  background-color: var(--zg-overlay-bg);
  backdrop-filter: blur(4px);
  -webkit-backdrop-filter: blur(4px);
}

.ai-backdrop.is-modal {
  backdrop-filter: blur(6px);
  -webkit-backdrop-filter: blur(6px);
}

/* 工作台主容器：支持 docked（右侧并排停靠）与 modal（居中双栏聚焦） */
.ai-workspace {
  position: fixed;
  z-index: 75;
  display: flex;
  flex-direction: row;
  background-color: var(--zg-bg-canvas);
  color: var(--zg-text-primary);
  overflow: hidden;
  transition: var(--zg-theme-transition);
}

/* 形态 1：右侧并排停靠分栏 */
.ai-workspace.is-docked {
  top: 0;
  right: 0;
  bottom: 0;
  width: 100vw;
  border-left: 1px solid var(--zg-border-default);
  box-shadow: var(--zg-shadow-popover);
}

@media (min-width: 640px) {
  .ai-workspace.is-docked {
    width: min(440px, 100vw);
  }
}

@media (min-width: 1024px) {
  .ai-workspace.is-docked {
    width: var(--zg-ai-dock-width, 408px);
    box-shadow: none;
  }
}

.ai-workspace.is-resizing {
  transition: none !important;
  user-select: none;
}

/* 形态 2：居中双栏聚焦弹窗 */
.ai-workspace.is-modal {
  inset: 0;
  width: 100vw;
  height: 100dvh;
  border-radius: 0;
  box-shadow: var(--zg-shadow-popover);
}

@media (min-width: 768px) {
  .ai-workspace.is-modal {
    top: 50%;
    left: 50%;
    right: auto;
    bottom: auto;
    transform: translate(-50%, -50%);
    width: min(1100px, calc(100vw - 48px));
    height: min(86vh, 840px);
    border-radius: 16px;
    border: 1px solid var(--zg-border-default);
  }
}

/* 右侧停靠模式左边缘拖拽调宽分隔条 */
.ai-resize-handle {
  position: absolute;
  top: 0;
  left: -3px;
  bottom: 0;
  width: 7px;
  z-index: 20;
  cursor: col-resize;
}

.ai-resize-handle::after {
  content: "";
  position: absolute;
  top: 0;
  bottom: 0;
  left: 3px;
  width: 2px;
  background-color: transparent;
  transition: background-color 140ms var(--zg-ease);
}

.ai-resize-handle:hover::after,
.ai-workspace.is-resizing .ai-resize-handle::after {
  background-color: var(--zg-accent);
}

/* 聚焦模式左侧常驻历史栏 */
.ai-modal-sidebar {
  width: 252px;
  flex-shrink: 0;
  flex-direction: column;
  border-right: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-subtle);
}

.ai-modal-sidebar-head {
  display: flex;
  align-items: center;
  height: 48px;
  padding: 0 10px;
  border-bottom: 1px solid var(--zg-border-subtle);
  flex-shrink: 0;
}

.ai-new-chat-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 100%;
  height: 32px;
  border-radius: 8px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-primary);
  font-size: 12.5px;
  font-weight: 560;
  cursor: pointer;
  box-shadow: var(--zg-shadow-soft);
  transition:
    border-color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.ai-new-chat-btn:hover {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

/* 主对话区列 */
.ai-main-stage {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
  height: 100%;
}

.ai-column-inner {
  width: 100%;
  max-width: 660px;
  margin-left: auto;
  margin-right: auto;
}

.ai-workspace-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  height: 48px;
  padding: 0 12px;
  border-bottom: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-canvas);
  flex-shrink: 0;
}

.ai-icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 7px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--zg-text-secondary);
  cursor: pointer;
  transition:
    background-color 140ms var(--zg-ease),
    border-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.ai-icon-btn:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.ai-icon-btn.is-active {
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-primary);
}

.ai-mode-switch-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  height: 30px;
  padding: 0 8px;
  border-radius: 7px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--zg-text-secondary);
  font-weight: 520;
  cursor: pointer;
  transition:
    background-color 140ms var(--zg-ease),
    border-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.ai-mode-switch-btn:hover {
  background-color: var(--zg-bg-hover);
  border-color: var(--zg-border-default);
  color: var(--zg-text-primary);
}

.ai-mismatch-banner {
  padding: 9px 14px;
  border-bottom: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-subtle);
  flex-shrink: 0;
}

.ai-banner-btn {
  display: inline-flex;
  align-items: center;
  height: 24px;
  padding: 0 9px;
  border-radius: 6px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-secondary);
  font-size: 11.5px;
  font-weight: 500;
  cursor: pointer;
  transition: border-color 130ms var(--zg-ease), color 130ms var(--zg-ease);
}

.ai-banner-btn:hover {
  border-color: var(--zg-border-strong);
  color: var(--zg-text-primary);
}

.ai-banner-btn.is-primary {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

/* 停靠态历史会话覆盖层 */
.ai-history-panel {
  position: absolute;
  inset: 0;
  z-index: 15;
  display: flex;
  flex-direction: column;
  background-color: var(--zg-bg-canvas);
}

.ai-history-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  border-bottom: 1px solid var(--zg-border-subtle);
}

.ai-history-search {
  display: flex;
  align-items: center;
  gap: 7px;
  flex: 1;
  height: 31px;
  padding: 0 9px;
  border-radius: 8px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
}

.ai-history-search-input {
  width: 100%;
  border: 0;
  background: transparent;
  color: var(--zg-text-primary);
  font-size: 12px;
  outline: none;
}

.ai-history-list {
  flex: 1;
  overflow-y: auto;
  padding: 8px 8px 20px;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.ai-session-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 9px;
  border-radius: 8px;
  border: 1px solid transparent;
  cursor: pointer;
  transition: background-color 140ms var(--zg-ease), border-color 140ms var(--zg-ease);
}

.ai-session-item:hover {
  background-color: var(--zg-bg-hover);
}

.ai-session-item.is-active {
  background-color: var(--zg-accent-soft);
  border-color: var(--zg-accent-border);
}

.ai-session-scope-badge {
  max-width: 136px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  padding: 1px 6px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 500;
}

.ai-session-scope-badge.is-all {
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-secondary);
}

.ai-session-scope-badge.is-doc {
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.ai-rename-input {
  flex: 1;
  min-width: 0;
  height: 27px;
  padding: 0 7px;
  border-radius: 6px;
  border: 1px solid var(--zg-accent-border);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-primary);
  font-size: 12px;
  outline: none;
}

.ai-mini-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 6px;
  border: 0;
  background: transparent;
  color: var(--zg-text-muted);
  cursor: pointer;
}

.ai-mini-action:hover {
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-primary);
}

.ai-mini-action.is-danger:hover {
  background-color: var(--zg-callout-danger-bg);
  color: var(--zg-callout-danger-title);
}

/* 消息流滚动区 */
.ai-messages-scroll {
  flex: 1;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: 20px 18px 24px;
  scrollbar-width: thin;
  scrollbar-color: var(--zg-scrollbar-thumb) transparent;
}

.ai-messages-scroll::-webkit-scrollbar,
.ai-history-list::-webkit-scrollbar {
  width: 6px;
}

.ai-messages-scroll::-webkit-scrollbar-track,
.ai-history-list::-webkit-scrollbar-track {
  background: transparent;
}

.ai-messages-scroll::-webkit-scrollbar-thumb,
.ai-history-list::-webkit-scrollbar-thumb {
  border-radius: 999px;
  background-color: var(--zg-scrollbar-thumb);
}

.ai-messages-scroll::-webkit-scrollbar-thumb:hover,
.ai-history-list::-webkit-scrollbar-thumb:hover {
  background-color: var(--zg-scrollbar-thumb-hover);
}

.ai-unconfigured-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 100%;
  padding: 24px 12px;
  text-align: center;
}

.ai-empty-state {
  display: flex;
  flex-direction: column;
  justify-content: center;
  min-height: 100%;
  padding: 24px 6px 36px;
}

.ai-empty-inner {
  width: 100%;
  max-width: 480px;
  margin: 0 auto;
}

.ai-empty-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  letter-spacing: -0.025em;
  line-height: 1.3;
  color: var(--zg-text-primary);
}

.ai-empty-desc {
  margin: 8px 0 0;
  font-size: 13px;
  line-height: 1.65;
  color: var(--zg-text-muted);
}

.ai-prompt-list {
  margin-top: 22px;
  border-top: 1px solid var(--zg-border-subtle);
}

.ai-quick-prompt {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  padding: 11px 10px;
  border: 0;
  border-bottom: 1px solid var(--zg-border-subtle);
  background: transparent;
  color: var(--zg-text-secondary);
  font-size: 13px;
  line-height: 1.5;
  cursor: pointer;
  transition:
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease),
    padding-left 140ms var(--zg-ease);
}

.ai-quick-arrow {
  color: var(--zg-text-faint);
  opacity: 0.65;
  transition:
    color 140ms var(--zg-ease),
    opacity 140ms var(--zg-ease),
    transform 140ms var(--zg-ease);
}

.ai-quick-prompt:hover {
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-primary);
  padding-left: 14px;
}

.ai-quick-prompt:hover .ai-quick-arrow {
  color: var(--zg-accent-text);
  opacity: 1;
  transform: translate(1.5px, -1.5px);
}

.ai-unconfigured-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border-radius: 12px;
  border: 1px solid var(--zg-callout-warning-border);
  background-color: var(--zg-callout-warning-bg);
  color: var(--zg-callout-warning-title);
}

.ai-admin-jump-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 14px;
  border-radius: 8px;
  border: 1px solid var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
  transition: background-color 140ms var(--zg-ease), border-color 140ms var(--zg-ease);
}

.ai-admin-jump-btn:hover {
  border-color: var(--zg-accent);
  background-color: var(--zg-accent-soft-hover);
}

.ai-message-list {
  display: flex;
  flex-direction: column;
  gap: 22px;
}

.ai-msg-row.is-user {
  display: flex;
  justify-content: flex-end;
}

.ai-user-bubble {
  max-width: 86%;
  padding: 10px 14px;
  border-radius: 14px 14px 4px 14px;
  border: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-primary);
  font-size: 13.5px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-word;
}

.ai-assistant-block {
  display: flex;
  flex-direction: column;
  gap: 9px;
  min-width: 0;
}

/* Agent 步骤折叠条与思考面板 */
.ai-steps-box,
.ai-reasoning-box {
  border-radius: 10px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  overflow: hidden;
}

.ai-steps-trigger,
.ai-reasoning-trigger {
  display: flex;
  align-items: center;
  gap: 7px;
  width: 100%;
  height: 32px;
  padding: 0 10px;
  border: 0;
  background: transparent;
  color: var(--zg-text-secondary);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color 130ms var(--zg-ease);
}

.ai-steps-trigger:hover,
.ai-reasoning-trigger:hover {
  background-color: var(--zg-bg-hover);
}

.ai-steps-list {
  border-top: 1px solid var(--zg-border-subtle);
  padding: 8px 10px;
  display: flex;
  flex-direction: column;
  gap: 7px;
}

.ai-step-item {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.ai-step-dot {
  width: 7px;
  height: 7px;
  margin-top: 5px;
  border-radius: 999px;
  flex-shrink: 0;
}

.ai-step-dot.is-running {
  background-color: var(--zg-accent);
  animation: ai-pulse 1.2s ease-in-out infinite;
}

.ai-step-dot.is-done {
  background-color: var(--zg-status-ok);
}

.ai-step-dot.is-error {
  background-color: var(--zg-status-err);
}

.ai-reasoning-content {
  border-top: 1px solid var(--zg-border-subtle);
  padding: 9px 11px;
  max-height: 220px;
  overflow-y: auto;
  font-size: 12px;
  line-height: 1.65;
  color: var(--zg-text-muted);
  white-space: pre-wrap;
  word-break: break-word;
}

.ai-typing-indicator {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 6px 2px;
}

.ai-typing-dot {
  width: 5.5px;
  height: 5.5px;
  border-radius: 999px;
  background-color: var(--zg-accent);
  opacity: 0.35;
  animation: ai-typing 1.1s ease-in-out infinite;
}

.ai-typing-dot:nth-child(2) {
  animation-delay: 0.16s;
}

.ai-typing-dot:nth-child(3) {
  animation-delay: 0.32s;
}

.ai-streaming-status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--zg-text-muted);
}

.ai-scroll-bottom-btn {
  position: absolute;
  left: 50%;
  bottom: 136px;
  z-index: 12;
  transform: translateX(-50%);
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 30px;
  padding: 0 12px;
  border-radius: 999px;
  border: 1px solid var(--zg-border-strong);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-primary);
  font-size: 11.5px;
  font-weight: 500;
  cursor: pointer;
  box-shadow: var(--zg-shadow-popover);
  transition:
    border-color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease),
    transform 140ms var(--zg-ease);
}

.ai-scroll-bottom-btn:hover {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.ai-error-notice {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 8px 11px;
  border-radius: 9px;
  border: 1px solid var(--zg-callout-danger-border);
  background-color: var(--zg-callout-danger-bg);
  color: var(--zg-callout-danger-title);
  font-size: 12px;
  line-height: 1.5;
}

/* 精简引用来源胶囊 */
.ai-citations-section {
  margin-top: 4px;
  padding-top: 9px;
  border-top: 1px solid var(--zg-border-subtle);
}

.ai-citation-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  max-width: 100%;
  height: 26px;
  padding: 0 9px 0 5px;
  border-radius: 999px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-secondary);
  font-size: 11.5px;
  font-weight: 500;
  cursor: pointer;
  transition:
    border-color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.ai-citation-chip:hover {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.ai-citation-index {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 16px;
  height: 16px;
  padding: 0 4px;
  border-radius: 999px;
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-muted);
  font-family: var(--zg-font-mono);
  font-size: 10px;
  font-weight: 600;
  flex-shrink: 0;
}

.ai-citation-chip:hover .ai-citation-index {
  background-color: var(--zg-accent);
  color: var(--zg-text-on-accent);
}

.ai-citation-web-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 16px;
  height: 16px;
  border-radius: 999px;
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-muted);
  flex-shrink: 0;
}

.ai-citation-chip.is-web:hover .ai-citation-web-badge {
  background-color: var(--zg-accent);
  color: var(--zg-text-on-accent);
}

/* 消息底部操作栏 */
.ai-msg-footer {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  margin-top: 2px;
}

.ai-msg-action {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 24px;
  padding: 0 7px;
  border-radius: 6px;
  border: 0;
  background: transparent;
  color: var(--zg-text-muted);
  font-size: 11.5px;
  cursor: pointer;
  transition: background-color 130ms var(--zg-ease), color 130ms var(--zg-ease);
}

.ai-msg-action:hover:not(:disabled) {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.ai-msg-action:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

/* 底部一体化悬浮输入卡 */
.ai-input-footer {
  padding: 6px 16px calc(16px + env(safe-area-inset-bottom, 0px));
  background-color: var(--zg-bg-canvas);
  flex-shrink: 0;
}

.ai-composer-card {
  display: flex;
  flex-direction: column;
  border-radius: 14px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-card);
  overflow: hidden;
  transition:
    border-color 160ms var(--zg-ease),
    box-shadow 160ms var(--zg-ease);
}

.ai-composer-card:focus-within {
  border-color: var(--zg-border-strong);
  box-shadow:
    var(--zg-shadow-card),
    0 0 0 3px var(--zg-accent-soft);
}

/* 划词引用附带卡 */
.ai-quote-chip {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
  margin: 8px 10px 0;
  padding: 7px 9px;
  border-radius: 8px;
  border: 1px solid var(--zg-border-subtle);
  border-left: 2.5px solid var(--zg-accent);
  background-color: var(--zg-bg-subtle);
}

.ai-quote-excerpt {
  margin: 2px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: var(--zg-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  word-break: break-word;
}

.ai-quote-clear {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border-radius: 5px;
  border: 0;
  background: transparent;
  color: var(--zg-text-faint);
  cursor: pointer;
  flex-shrink: 0;
}

.ai-quote-clear:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.ai-textarea {
  width: 100%;
  min-height: 46px;
  max-height: 150px;
  padding: 12px 14px 6px;
  border: 0;
  background: transparent;
  color: var(--zg-text-primary);
  font-family: var(--zg-font-sans);
  font-size: 13.5px;
  line-height: 1.55;
  resize: none;
  outline: none;
}

.ai-textarea::placeholder {
  color: var(--zg-text-faint);
}

.ai-composer-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 8px 8px 10px;
}

.ai-composer-controls {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  min-width: 0;
  flex: 1;
}

.ai-scope-segment {
  display: inline-flex;
  align-items: center;
  padding: 2px;
  border-radius: 8px;
  background-color: var(--zg-bg-subtle);
  border: 1px solid var(--zg-border-subtle);
  flex-shrink: 0;
}

.ai-scope-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 22px;
  padding: 0 8px;
  border-radius: 6px;
  border: 0;
  background: transparent;
  color: var(--zg-text-muted);
  font-size: 11.5px;
  font-weight: 500;
  cursor: pointer;
  transition:
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease),
    box-shadow 140ms var(--zg-ease);
}

.ai-scope-btn:hover:not(:disabled):not(.is-active) {
  color: var(--zg-text-primary);
}

.ai-scope-btn.is-active {
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-primary);
  font-weight: 600;
  box-shadow: var(--zg-shadow-soft);
}

.ai-scope-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.ai-model-select-wrap {
  min-width: 112px;
  max-width: 176px;
}

.ai-model-select-wrap :deep(.n-base-selection) {
  --n-border: 1px solid transparent !important;
  --n-border-hover: 1px solid var(--zg-border-default) !important;
  --n-border-active: 1px solid var(--zg-border-strong) !important;
  --n-border-focus: 1px solid var(--zg-border-strong) !important;
  --n-box-shadow-active: none !important;
  --n-box-shadow-focus: none !important;
  --n-color: transparent !important;
  --n-color-active: var(--zg-bg-subtle) !important;
  --n-height: 26px !important;
  --n-font-size: 11.5px !important;
  --n-border-radius: 7px !important;
}

.ai-model-select-wrap :deep(.n-base-selection:hover) {
  background-color: var(--zg-bg-hover);
}

.ai-send-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 9px;
  border: 0;
  background-color: var(--zg-accent);
  color: var(--zg-text-on-accent);
  cursor: pointer;
  flex-shrink: 0;
  transition:
    background-color 140ms var(--zg-ease),
    opacity 140ms var(--zg-ease),
    transform 120ms var(--zg-ease);
}

.ai-send-btn:hover:not(:disabled) {
  background-color: var(--zg-accent-hover);
}

.ai-send-btn:disabled {
  opacity: 0.3;
  cursor: not-allowed;
}

.ai-stop-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 5px;
  height: 30px;
  padding: 0 10px;
  border-radius: 9px;
  border: 0;
  background-color: var(--zg-status-err);
  color: #ffffff;
  font-size: 11.5px;
  font-weight: 600;
  cursor: pointer;
  flex-shrink: 0;
  transition: opacity 140ms var(--zg-ease);
}

.ai-stop-btn:hover {
  opacity: 0.9;
}

/* 动画与转场 */
@keyframes ai-typing {
  0%,
  100% {
    opacity: 0.3;
    transform: translateY(0);
  }
  50% {
    opacity: 1;
    transform: translateY(-2.5px);
  }
}

@keyframes ai-pulse {
  0%,
  100% {
    opacity: 0.45;
  }
  50% {
    opacity: 1;
  }
}

.ai-dock-slide-enter-active,
.ai-dock-slide-leave-active {
  transition: transform 200ms var(--zg-ease), opacity 180ms var(--zg-ease);
}

.ai-dock-slide-enter-from,
.ai-dock-slide-leave-to {
  transform: translateX(100%);
  opacity: 0.7;
}

.ai-modal-pop-enter-active,
.ai-modal-pop-leave-active {
  transition: opacity 170ms var(--zg-ease), transform 190ms var(--zg-ease);
}

.ai-modal-pop-enter-from,
.ai-modal-pop-leave-to {
  opacity: 0;
}

@media (min-width: 768px) {
  .ai-modal-pop-enter-from,
  .ai-modal-pop-leave-to {
    transform: translate(-50%, -48%) scale(0.975);
  }
}

.ai-fade-enter-active,
.ai-fade-leave-active,
.ai-history-fade-enter-active,
.ai-history-fade-leave-active {
  transition: opacity 160ms var(--zg-ease);
}

.ai-fade-enter-from,
.ai-fade-leave-to,
.ai-history-fade-enter-from,
.ai-history-fade-leave-to {
  opacity: 0;
}
</style>
