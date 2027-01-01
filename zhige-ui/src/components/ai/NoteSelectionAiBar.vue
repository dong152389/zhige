<script setup lang="ts">
/**
 * 文章阅读区划词浮条组件。
 * 监听正文容器内的文本选中事件，在选区上方（靠近顶栏时自动翻转至下方）弹出紧凑动作条，
 * 支持一键「解释」「总结」或附带选中片段打开右侧停靠分栏「问 AI」。
 */
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { BookOpenCheck, ListFilter, MessageSquarePlus } from 'lucide-vue-next'
import { useAiStore } from '@/stores/ai'

const props = defineProps<{
  /** 文章正文宿主容器 DOM 引用（严格限定划词触发范围） */
  containerEl: HTMLElement | null
  /** 当前阅读文章标题 */
  docTitle: string
  /** 是否启用划词浮条 */
  enabled: boolean
}>()

const aiStore = useAiStore()

const visible = ref(false)
const selectedText = ref('')
const posLeft = ref(0)
const posTop = ref(0)
const placedBelow = ref(false)
const barRef = ref<HTMLElement | null>(null)

let selectionTimer: number | null = null

/** 最小与最大可触发划词的文本长度限制 */
const MIN_SELECTION_CHARS = 2
const MAX_SELECTION_CHARS = 1800

/** 清理防抖定时器 */
function clearSelectionTimer(): void {
  if (selectionTimer !== null) {
    window.clearTimeout(selectionTimer)
    selectionTimer = null
  }
}

/** 收起划词浮条 */
function hideBar(): void {
  visible.value = false
}

/**
 * 判断 DOM 节点是否位于当前文章正文容器内部，且不属于交互输入元素。
 *
 * @param node 待判断节点
 * @param container 正文容器元素
 * @returns 合法正文选区节点返回 true
 */
function isValidArticleNode(node: Node | null, container: HTMLElement): boolean {
  if (!node) return false
  const el = node instanceof Element ? node : node.parentElement
  if (!el || !container.contains(el)) return false
  if (el.closest('input, textarea, button, [contenteditable="true"]')) return false
  return true
}

/**
 * 检测当前浏览器文本选区并在合法时计算浮条屏幕坐标。
 */
function inspectSelection(): void {
  if (!props.enabled || !props.containerEl) {
    hideBar()
    return
  }

  const selection = window.getSelection()
  if (!selection || selection.isCollapsed || selection.rangeCount === 0) {
    hideBar()
    return
  }

  const container = props.containerEl
  if (
    !isValidArticleNode(selection.anchorNode, container) ||
    !isValidArticleNode(selection.focusNode, container)
  ) {
    hideBar()
    return
  }

  const text = selection.toString().replace(/\s+\n/g, '\n').trim()
  if (text.length < MIN_SELECTION_CHARS || text.length > MAX_SELECTION_CHARS) {
    hideBar()
    return
  }

  const range = selection.getRangeAt(0)
  const rect = range.getBoundingClientRect()
  if (!rect || (rect.width === 0 && rect.height === 0)) {
    hideBar()
    return
  }

  const barHalfWidth = 128
  const rawCenterX = rect.left + rect.width / 2
  const clampedX = Math.max(
    barHalfWidth + 12,
    Math.min(window.innerWidth - barHalfWidth - 12, rawCenterX),
  )

  const shouldPlaceBelow = rect.top < 116
  placedBelow.value = shouldPlaceBelow
  posLeft.value = Math.round(clampedX)
  posTop.value = Math.round(shouldPlaceBelow ? rect.bottom + 10 : rect.top - 10)
  selectedText.value = text
  visible.value = true
}

/** 延迟 50ms 复核选区，避免拖拽选词过程中高频抖动 */
function scheduleInspect(): void {
  clearSelectionTimer()
  selectionTimer = window.setTimeout(() => {
    selectionTimer = null
    inspectSelection()
  }, 50)
}

/** 清除当前文本选区并收起浮条 */
function clearAndDismiss(): void {
  hideBar()
  try {
    window.getSelection()?.removeAllRanges()
  } catch {
    // 忽略浏览器选区清理限制
  }
}

/**
 * 将划选文本整理为 Markdown 引用块。
 *
 * @param text 原始划选文本
 * @returns 引用块字符串
 */
function toBlockquote(text: string): string {
  return text
    .trim()
    .split(/\r?\n/)
    .map((line) => `> ${line}`)
    .join('\n')
}

/** 一键调用右侧停靠分栏「解释这段」 */
function handleExplain(): void {
  const quote = selectedText.value.trim()
  if (!quote) return
  clearAndDismiss()
  void aiStore.triggerContextualAsk({
    scope: 'DOC',
    mode: 'docked',
    autoSend: true,
    prompt: `请结合《${props.docTitle}》的上下文，用通俗清晰的方式解释下面这段内容，并指出其中的关键概念或潜在注意点：\n\n${toBlockquote(quote)}`,
  })
}

/** 一键调用右侧停靠分栏「总结这段」 */
function handleSummarize(): void {
  const quote = selectedText.value.trim()
  if (!quote) return
  clearAndDismiss()
  void aiStore.triggerContextualAsk({
    scope: 'DOC',
    mode: 'docked',
    autoSend: true,
    prompt: `请用精炼的要点提炼下面这段内容的核心结论：\n\n${toBlockquote(quote)}`,
  })
}

/** 将选中片段附带至右侧停靠分栏输入框并聚焦光标，由用户自由追问 */
function handleAskCustom(): void {
  const quote = selectedText.value.trim()
  if (!quote) return
  clearAndDismiss()
  void aiStore.triggerContextualAsk({
    scope: 'DOC',
    mode: 'docked',
    autoSend: false,
    quote,
  })
}

/**
 * 监听全局鼠标按下事件：点击浮条外部时立即隐藏浮条。
 *
 * @param event 原生鼠标事件
 */
function handleDocumentPointerDown(event: PointerEvent): void {
  if (!visible.value) return
  const target = event.target as Node | null
  if (target && barRef.value?.contains(target)) return
  hideBar()
}

/** 监听鼠标抬起事件，迅速响应划词结束 */
function handleMouseUp(event: MouseEvent): void {
  const target = event.target as Node | null
  if (target && barRef.value?.contains(target)) return
  scheduleInspect()
}

/** 监听键盘选词结束与 Escape 取消 */
function handleKeyUp(event: KeyboardEvent): void {
  if (event.key === 'Escape') {
    hideBar()
    return
  }
  if (event.shiftKey || event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
    scheduleInspect()
  }
}

/** 页面滚动或窗口缩放时自动隐藏浮条，避免坐标悬空错位 */
function handleViewportShift(): void {
  if (visible.value) {
    hideBar()
  }
}

watch(
  () => [props.enabled, props.containerEl, props.docTitle],
  () => {
    hideBar()
  },
)

onMounted(() => {
  document.addEventListener('mouseup', handleMouseUp)
  document.addEventListener('keyup', handleKeyUp)
  document.addEventListener('pointerdown', handleDocumentPointerDown)
  window.addEventListener('scroll', handleViewportShift, { passive: true })
  window.addEventListener('resize', handleViewportShift, { passive: true })
})

onBeforeUnmount(() => {
  clearSelectionTimer()
  document.removeEventListener('mouseup', handleMouseUp)
  document.removeEventListener('keyup', handleKeyUp)
  document.removeEventListener('pointerdown', handleDocumentPointerDown)
  window.removeEventListener('scroll', handleViewportShift)
  window.removeEventListener('resize', handleViewportShift)
})
</script>

<template>
  <Teleport to="body">
    <Transition name="sel-bar-pop">
      <div
        v-if="visible"
        ref="barRef"
        class="sel-ai-bar"
        :class="{ 'is-below': placedBelow }"
        :style="{ left: `${posLeft}px`, top: `${posTop}px` }"
        role="toolbar"
        aria-label="划词 AI 快捷操作"
        @mousedown.prevent
      >
        <button
          type="button"
          class="sel-ai-btn"
          title="结合本文上下文解释选中内容"
          @click="handleExplain"
        >
          <BookOpenCheck :size="13.5" class="sel-ai-icon" />
          <span>解释</span>
        </button>

        <span class="sel-ai-divider" aria-hidden="true" />

        <button
          type="button"
          class="sel-ai-btn"
          title="提炼选中内容的核心要点"
          @click="handleSummarize"
        >
          <ListFilter :size="13.5" class="sel-ai-icon" />
          <span>总结</span>
        </button>

        <span class="sel-ai-divider" aria-hidden="true" />

        <button
          type="button"
          class="sel-ai-btn is-primary"
          title="附带选中片段到右侧分栏自由提问"
          @click="handleAskCustom"
        >
          <MessageSquarePlus :size="13.5" />
          <span>问 AI</span>
        </button>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.sel-ai-bar {
  position: fixed;
  z-index: 82;
  transform: translate(-50%, -100%);
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 4px;
  border-radius: 10px;
  border: 1px solid var(--zg-border-strong);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-popover), var(--zg-specular-top);
  user-select: none;
}

.sel-ai-bar.is-below {
  transform: translate(-50%, 0);
}

.sel-ai-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 28px;
  padding: 0 10px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--zg-text-primary);
  font-size: 12px;
  font-weight: 540;
  white-space: nowrap;
  cursor: pointer;
  transition:
    background-color 120ms var(--zg-ease),
    color 120ms var(--zg-ease);
}

.sel-ai-btn:hover {
  background-color: var(--zg-bg-hover);
}

.sel-ai-btn.is-primary {
  color: var(--zg-accent-text);
  font-weight: 600;
}

.sel-ai-btn.is-primary:hover {
  background-color: var(--zg-accent-soft);
}

.sel-ai-icon {
  color: var(--zg-text-muted);
}

.sel-ai-btn:hover .sel-ai-icon {
  color: var(--zg-text-primary);
}

.sel-ai-divider {
  width: 1px;
  height: 14px;
  background-color: var(--zg-border-subtle);
  flex-shrink: 0;
}

.sel-bar-pop-enter-active,
.sel-bar-pop-leave-active {
  transition: opacity 130ms var(--zg-ease), transform 130ms var(--zg-ease);
}

.sel-bar-pop-enter-from,
.sel-bar-pop-leave-to {
  opacity: 0;
  transform: translate(-50%, calc(-100% + 4px)) scale(0.96);
}

.sel-ai-bar.is-below.sel-bar-pop-enter-from,
.sel-ai-bar.is-below.sel-bar-pop-leave-to {
  transform: translate(-50%, -4px) scale(0.96);
}
</style>
