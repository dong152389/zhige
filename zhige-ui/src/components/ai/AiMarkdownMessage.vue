<script setup lang="ts">
/**
 * AI 对话消息 Markdown 安全渲染组件。
 * 严格复用全站唯一渲染管线 `src/markdown/renderer.ts`（含 `html: false`、Shiki、KaTeX、DOMPurify 清洗），
 * 并按需异步渲染 Mermaid 图表、支持多标签代码组切换与代码块一键复制。
 */
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { renderMermaidBlocks } from '@/markdown/mermaid'
import { renderMarkdown, shikiReadyVersion } from '@/markdown/renderer'
import { useThemeStore } from '@/stores/theme'

const props = withDefaults(
  defineProps<{
    /** 待渲染的原始 Markdown 回答文本 */
    content: string
    /** 是否处于流式输出阶段（启用节流渲染、未闭合围栏补齐与闪烁光标） */
    streaming?: boolean
  }>(),
  {
    streaming: false,
  },
)

const themeStore = useThemeStore()
const articleRef = ref<HTMLElement | null>(null)
const renderedHtml = ref('')

let renderTimer: number | null = null
let lastRenderAt = 0
const STREAM_RENDER_INTERVAL_MS = 36

/**
 * 在流式输出阶段自动临时补齐尚未闭合的围栏代码块（``` 或 ~~~），
 * 避免代码生成过程中出现原始反引号抖动，提升实时代码高亮阅读观感。
 *
 * @param markdown 原始 Markdown 文本
 * @returns 适合流式安全渲染的 Markdown 文本
 */
function normalizeStreamingMarkdown(markdown: string): string {
  if (!props.streaming || !markdown) return markdown
  const lines = markdown.split(/\r?\n/)
  let activeMarkerChar = ''
  let activeMarkerLen = 0

  for (const line of lines) {
    const trimmed = line.trimStart()
    if (!activeMarkerChar) {
      const open = trimmed.match(/^(`{3,}|~{3,})(.*)$/)
      if (open) {
        const fence = open[1]!
        const info = open[2] ?? ''
        if (!(fence[0] === '`' && info.includes('`'))) {
          activeMarkerChar = fence[0]!
          activeMarkerLen = fence.length
        }
      }
    } else {
      const closeRe = new RegExp(`^${activeMarkerChar}{${activeMarkerLen},}\\s*$`)
      if (closeRe.test(trimmed)) {
        activeMarkerChar = ''
        activeMarkerLen = 0
      }
    }
  }

  if (activeMarkerChar) {
    return `${markdown}\n${activeMarkerChar.repeat(activeMarkerLen)}`
  }
  return markdown
}

/**
 * 执行一次全站统一管线的安全 Markdown 渲染并更新视图 HTML。
 */
function renderNow(): void {
  if (renderTimer !== null) {
    window.clearTimeout(renderTimer)
    renderTimer = null
  }
  lastRenderAt = performance.now()
  if (!props.content) {
    renderedHtml.value = ''
    return
  }
  renderedHtml.value = renderMarkdown(normalizeStreamingMarkdown(props.content)).html
}

/**
 * 在流式高频增量到达时按 ~36ms 节奏节流重渲染 Markdown，首帧与流结束立即同步渲染，避免长文卡死主线程。
 *
 * @param immediate 是否跳过节流立即渲染
 */
function scheduleMarkdownRender(immediate = false): void {
  if (immediate || !props.streaming || !renderedHtml.value) {
    renderNow()
    return
  }
  const elapsed = performance.now() - lastRenderAt
  if (elapsed >= STREAM_RENDER_INTERVAL_MS) {
    renderNow()
    return
  }
  if (renderTimer === null) {
    renderTimer = window.setTimeout(() => {
      renderTimer = null
      renderNow()
    }, STREAM_RENDER_INTERVAL_MS - elapsed)
  }
}

watch(
  () => props.content,
  () => {
    scheduleMarkdownRender(false)
  },
  { immediate: true },
)

watch(
  () => shikiReadyVersion.value,
  () => {
    scheduleMarkdownRender(true)
  },
)

let mermaidTimer: number | null = null
let mermaidRunId = 0

/**
 * 异步调度 Mermaid 图表渲染，通过序号避免并发过期任务覆盖最新 DOM。
 *
 * @param immediate 是否跳过防抖立即重绘（例如亮/暗主题切换）
 */
async function scheduleMermaid(immediate = false): Promise<void> {
  if (mermaidTimer !== null) {
    window.clearTimeout(mermaidTimer)
    mermaidTimer = null
  }
  const runId = ++mermaidRunId

  /** 执行单次 Mermaid 图表渲染 */
  const execute = async (): Promise<void> => {
    await nextTick()
    if (runId !== mermaidRunId || !articleRef.value) return
    await renderMermaidBlocks(articleRef.value, themeStore.isDark, () => runId !== mermaidRunId)
  }

  if (immediate) {
    await execute()
  } else {
    mermaidTimer = window.setTimeout(
      () => {
        mermaidTimer = null
        void execute()
      },
      props.streaming ? 380 : 180,
    )
  }
}

watch(
  () => renderedHtml.value,
  () => {
    void scheduleMermaid(false)
  },
  { immediate: true },
)

watch(
  () => themeStore.isDark,
  () => {
    void scheduleMermaid(true)
  },
)

watch(
  () => props.streaming,
  (streaming, wasStreaming) => {
    if (wasStreaming && !streaming) {
      scheduleMarkdownRender(true)
      void scheduleMermaid(true)
    }
  },
)

onBeforeUnmount(() => {
  mermaidRunId += 1
  if (renderTimer !== null) {
    window.clearTimeout(renderTimer)
    renderTimer = null
  }
  if (mermaidTimer !== null) {
    window.clearTimeout(mermaidTimer)
    mermaidTimer = null
  }
})

/**
 * 将代码文本安全写入系统剪贴板，不支持 Clipboard API 时降级为选区复制。
 *
 * @param text 待复制的代码文本
 */
async function copyText(text: string): Promise<void> {
  if (navigator.clipboard && typeof navigator.clipboard.writeText === 'function') {
    try {
      await navigator.clipboard.writeText(text)
      return
    } catch {
      // 降级到传统 textarea 选区复制
    }
  }
  const textarea = document.createElement('textarea')
  textarea.value = text
  textarea.style.position = 'fixed'
  textarea.style.opacity = '0'
  document.body.appendChild(textarea)
  textarea.select()
  try {
    document.execCommand('copy')
  } finally {
    document.body.removeChild(textarea)
  }
}

/**
 * 委托处理渲染容器内的代码组 Tab 切换与代码块复制按钮点击。
 *
 * @param event 原生鼠标点击事件
 */
function handleClick(event: MouseEvent): void {
  const target = event.target as HTMLElement | null
  if (!target) return

  const tabBtn = target.closest<HTMLButtonElement>('.zg-code-group-tab')
  if (tabBtn) {
    const group = tabBtn.closest<HTMLElement>('.zg-code-group')
    const tabIndex = tabBtn.dataset.tabIndex
    if (!group || tabIndex === undefined) return

    group.querySelectorAll<HTMLButtonElement>('.zg-code-group-tab').forEach((btn) => {
      const active = btn.dataset.tabIndex === tabIndex
      btn.classList.toggle('is-active', active)
      btn.setAttribute('aria-selected', active ? 'true' : 'false')
    })
    group.querySelectorAll<HTMLElement>('.zg-code-group-panel').forEach((panel) => {
      panel.classList.toggle('is-active', panel.dataset.tabIndex === tabIndex)
    })
    return
  }

  const copyBtn = target.closest<HTMLButtonElement>('[data-copy-code]')
  if (copyBtn) {
    const card = copyBtn.closest<HTMLElement>('.zg-code-card')
    if (!card) return
    const activePanel = card.querySelector<HTMLElement>('.zg-code-group-panel.is-active') ?? card
    const codeLines = Array.from(activePanel.querySelectorAll<HTMLElement>('.code-line-content'))
    const text =
      codeLines.length > 0
        ? codeLines.map((el) => (el.textContent === ' ' ? '' : (el.textContent ?? ''))).join('\n')
        : (activePanel.querySelector('pre code')?.textContent ?? '')

    void copyText(text).then(() => {
      copyBtn.classList.add('is-copied')
      const label = copyBtn.querySelector<HTMLElement>('.code-copy-label')
      if (label) label.textContent = '已复制'
      window.setTimeout(() => {
        copyBtn.classList.remove('is-copied')
        if (label) label.textContent = '复制'
      }, 1500)
    })
  }
}
</script>

<template>
  <!-- eslint-disable vue/no-v-html -->
  <div
    ref="articleRef"
    class="reader-prose ai-md-prose"
    :class="{ 'is-streaming': streaming }"
    @click="handleClick"
    v-html="renderedHtml"
  />
  <!-- eslint-enable vue/no-v-html -->
</template>

<style scoped>
.ai-md-prose {
  max-width: 100%;
  font-size: 13.75px;
  line-height: 1.7;
  color: var(--zg-text-primary);
  word-break: break-word;
}

.ai-md-prose :deep(> :first-child) {
  margin-top: 0;
}

.ai-md-prose :deep(> :last-child) {
  margin-bottom: 0;
}

.ai-md-prose :deep(p) {
  margin: 0.65em 0;
}

.ai-md-prose :deep(h1),
.ai-md-prose :deep(h2),
.ai-md-prose :deep(h3),
.ai-md-prose :deep(h4) {
  margin: 1.15em 0 0.5em;
  line-height: 1.4;
}

.ai-md-prose :deep(h1) {
  font-size: 1.2em;
}

.ai-md-prose :deep(h2) {
  font-size: 1.12em;
  padding-bottom: 0.25em;
  border-bottom: 1px solid var(--zg-border-subtle);
}

.ai-md-prose :deep(h3) {
  font-size: 1.04em;
}

.ai-md-prose :deep(ul),
.ai-md-prose :deep(ol) {
  margin: 0.55em 0;
  padding-left: 1.35em;
}

.ai-md-prose :deep(li) {
  margin: 0.28em 0;
}

.ai-md-prose :deep(blockquote) {
  margin: 0.7em 0;
  padding: 0.45em 0.85em;
  font-size: 13px;
}

.ai-md-prose :deep(.zg-code-card) {
  margin: 0.8em 0;
}

.ai-md-prose :deep(.code-card-header) {
  padding: 6px 10px;
}

.ai-md-prose :deep(pre) {
  font-size: 12.25px;
}

.ai-md-prose :deep(table) {
  margin: 0.8em 0;
  font-size: 12.5px;
}

.ai-md-prose :deep(.zg-math-block) {
  margin: 0.75em 0;
  overflow-x: auto;
}

.ai-md-prose :deep(.zg-mermaid) {
  margin: 0.8em 0;
}

/* 流式输出实时闪烁光标：紧贴最后一个文本块末尾，直观展现生成进行态 */
.ai-md-prose.is-streaming :deep(> :last-child)::after {
  content: '';
  display: inline-block;
  width: 2.5px;
  height: 1.05em;
  margin-left: 3px;
  vertical-align: -0.18em;
  border-radius: 1px;
  background-color: var(--zg-accent);
  animation: ai-caret-blink 0.9s steps(2, start) infinite;
}

.ai-md-prose.is-streaming :deep(> .zg-code-card:last-child)::after,
.ai-md-prose.is-streaming :deep(> .zg-mermaid:last-child)::after,
.ai-md-prose.is-streaming :deep(> table:last-child)::after {
  display: none;
}

@keyframes ai-caret-blink {
  0%,
  45% {
    opacity: 1;
  }
  55%,
  100% {
    opacity: 0;
  }
}
</style>
