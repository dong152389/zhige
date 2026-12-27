<script setup lang="ts">
/**
 * 全站唯一 Markdown 预览渲染组件。
 * 复用统一渲染管线输出经 DOMPurify 清洗后的 HTML，支持 Shiki 无闪屏着色升级、Mermaid 图表按需渲染、代码组 Tab 切换、一键复制与源码行号同步滚动。
 */
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { renderMarkdown, shikiReadyVersion } from '@/markdown/renderer'
import { renderMermaidBlocks } from '@/markdown/mermaid'
import { useThemeStore } from '@/stores/theme'
import type { TocItem } from '@/types/doc'

const props = withDefaults(
  defineProps<{
    markdown: string
    emptyHint?: string
    /** 阅读端嵌入式模式：去除独立滚动容器与编辑器分栏内边距，随主文档自然流式排版 */
    embedded?: boolean
  }>(),
  {
    emptyHint: '左侧输入 Markdown 内容，此处实时呈现高质感阅读效果。',
    embedded: false,
  },
)

const emit = defineEmits<{
  (e: 'toc-change', toc: TocItem[]): void
}>()

const themeStore = useThemeStore()
const scrollContainerRef = ref<HTMLElement | null>(null)
const articleRef = ref<HTMLElement | null>(null)

const rendered = computed(() => {
  // 订阅 Shiki 加载 / 语言按需加载版本号，完成后自动无闪屏升级代码块着色
  void shikiReadyVersion.value
  return renderMarkdown(props.markdown)
})

const hasContent = computed(() => props.markdown.trim().length > 0)

watch(
  () => rendered.value.toc,
  (nextToc) => {
    emit('toc-change', nextToc)
  },
  { immediate: true },
)

let mermaidTimer: number | null = null
let mermaidRunId = 0

/**
 * 调度或立即执行文章内的 Mermaid 图表渲染，通过运行序号避免过期任务覆盖最新 DOM。
 *
 * @param immediate 是否跳过防抖延迟立即渲染（如主题切换时）
 * @returns 异步调度完成后的 Promise
 */
async function runMermaid(immediate = false): Promise<void> {
  if (mermaidTimer !== null) {
    window.clearTimeout(mermaidTimer)
    mermaidTimer = null
  }
  const currentRun = ++mermaidRunId

  /**
   * 实际执行 Mermaid 图表渲染的异步任务（跳过已过期序号）。
   *
   * @returns 渲染完成后的 Promise
   */
  const execute = async () => {
    await nextTick()
    if (currentRun !== mermaidRunId) return
    await renderMermaidBlocks(
      articleRef.value,
      themeStore.isDark,
      () => currentRun !== mermaidRunId,
    )
  }

  if (immediate) {
    await execute()
  } else {
    mermaidTimer = window.setTimeout(() => {
      mermaidTimer = null
      void execute()
    }, 180)
  }
}

watch(
  () => rendered.value.html,
  () => {
    void runMermaid(false)
  },
  { immediate: true },
)

watch(
  () => themeStore.isDark,
  () => {
    void runMermaid(true)
  },
)

onBeforeUnmount(() => {
  mermaidRunId += 1
  if (mermaidTimer !== null) {
    window.clearTimeout(mermaidTimer)
    mermaidTimer = null
  }
})

/**
 * 将指定文本复制到系统剪贴板，优先使用 Clipboard API，不支持时降级为选区复制。
 *
 * @param text 待复制的纯文本内容
 * @returns 复制操作完成后的 Promise
 */
async function copyText(text: string): Promise<void> {
  if (navigator.clipboard && typeof navigator.clipboard.writeText === 'function') {
    try {
      await navigator.clipboard.writeText(text)
      return
    } catch {
      // 降级到传统选区复制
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
 * 委托处理渲染容器内的点击事件，包括多标签代码组 Tab 切换与代码块一键复制。
 *
 * @param event 原生鼠标点击事件
 */
function handleArticleClick(event: MouseEvent): void {
  const target = event.target as HTMLElement | null
  if (!target) return

  // 1. 多标签代码组切换
  const tabBtn = target.closest<HTMLButtonElement>('.zg-code-group-tab')
  if (tabBtn) {
    const group = tabBtn.closest<HTMLElement>('.zg-code-group')
    const tabIndex = tabBtn.dataset.tabIndex
    if (!group || tabIndex === undefined) return

    const tabs = group.querySelectorAll<HTMLButtonElement>('.zg-code-group-tab')
    tabs.forEach((btn) => {
      const active = btn.dataset.tabIndex === tabIndex
      btn.classList.toggle('is-active', active)
      btn.setAttribute('aria-selected', active ? 'true' : 'false')
    })

    const panels = group.querySelectorAll<HTMLElement>('.zg-code-group-panel')
    panels.forEach((panel) => {
      panel.classList.toggle('is-active', panel.dataset.tabIndex === tabIndex)
    })
    return
  }

  // 2. 代码块一键复制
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
      }, 1600)
    })
  }
}

/**
 * 根据源码行号（从 1 开始）同步滚动预览容器。
 * 使用前后相邻的 `[data-line]` 块做线性插值，保证分栏滚动丝滑不跳变。
 *
 * @param targetLine 编辑器当前顶部对应的 1-indexed 源码行号
 */
function scrollToLine(targetLine: number): void {
  const container = scrollContainerRef.value
  const article = articleRef.value
  if (!container || !article) return

  if (targetLine <= 1) {
    container.scrollTop = 0
    return
  }

  const anchors = Array.from(article.querySelectorAll<HTMLElement>('[data-line]'))
    .map((el) => ({
      line: Number.parseInt(el.dataset.line ?? '', 10),
      el,
    }))
    .filter((item) => Number.isFinite(item.line) && item.line > 0)
    .sort((a, b) => a.line - b.line)

  if (anchors.length === 0) return

  const containerRect = container.getBoundingClientRect()
  /**
   * 计算目标标题或块级元素相对于滚动容器顶部的偏移像素值。
   *
   * @param el 目标 DOM 元素
   * @returns 相对滚动容器顶部的像素偏移量
   */
  const getOffsetTop = (el: HTMLElement): number =>
    el.getBoundingClientRect().top - containerRect.top + container.scrollTop

  let prev = anchors[0]!
  let next: { line: number; el: HTMLElement } | null = null

  for (const item of anchors) {
    if (item.line <= targetLine) {
      prev = item
    } else {
      next = item
      break
    }
  }

  const prevTop = getOffsetTop(prev.el)
  if (!next || next.line === prev.line) {
    container.scrollTop = Math.max(0, prevTop - 24)
    return
  }

  const nextTop = getOffsetTop(next.el)
  const ratio = Math.min(1, Math.max(0, (targetLine - prev.line) / (next.line - prev.line)))
  container.scrollTop = Math.max(0, prevTop + (nextTop - prevTop) * ratio - 24)
}

defineExpose({
  scrollToLine,
  scrollEl: scrollContainerRef,
  articleEl: articleRef,
})
</script>

<template>
  <template v-if="embedded">
    <!-- eslint-disable vue/no-v-html -->
    <article
      v-if="hasContent"
      ref="articleRef"
      class="reader-prose"
      @click="handleArticleClick"
      v-html="rendered.html"
    />
    <!-- eslint-enable vue/no-v-html -->
    <div v-else class="rd-empty-prose">
      <p>{{ emptyHint }}</p>
    </div>
  </template>

  <div v-else ref="scrollContainerRef" class="h-full overflow-y-auto bg-canvas px-6 py-8 md:px-10">
    <!-- eslint-disable vue/no-v-html -->
    <article
      v-if="hasContent"
      ref="articleRef"
      class="reader-prose mx-auto pb-16"
      @click="handleArticleClick"
      v-html="rendered.html"
    />
    <!-- eslint-enable vue/no-v-html -->

    <div
      v-else
      class="mx-auto flex h-full min-h-[260px] max-w-[460px] flex-col items-center justify-center text-center"
    >
      <p class="text-[14px] text-ink-muted">{{ emptyHint }}</p>
      <p class="mt-2 font-mono text-[11.5px] text-ink-faint">
        支持 GFM · Callout · 多标签代码组 · Shiki · Mermaid · KaTeX
      </p>
    </div>
  </div>
</template>

<style scoped>
.rd-empty-prose {
  padding: 28px 0;
  color: var(--zg-text-muted);
  font-size: 14.5px;
}
</style>
