<script setup lang="ts">
/**
 * 行内 KaTeX 数学公式（`$...$`）Vue NodeView 组件。
 * 常态展示经 DOMPurify 清洗的行内公式，点击弹出简洁小输入框实时编辑 LaTeX 源码。
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { NodeViewWrapper, nodeViewProps } from '@tiptap/vue-3'
import katex from 'katex'
import DOMPurify from 'dompurify'
import { Check, Trash2 } from 'lucide-vue-next'

const props = defineProps(nodeViewProps)

/** 根容器 DOM 引用（用于外部点击收起） */
const rootRef = ref<InstanceType<typeof NodeViewWrapper> | null>(null)
/** 行内输入框引用 */
const inputRef = ref<HTMLInputElement | null>(null)
/** 弹窗开关状态 */
const editing = ref(false)
/** 当前公式 LaTeX 源码 */
const latex = computed<string>(() => String(props.node.attrs.latex ?? ''))

/** 经 KaTeX 渲染并经 DOMPurify 清洗的安全 HTML */
const renderedHtml = computed<string>(() => {
  const source = latex.value.trim()
  if (!source) return ''
  try {
    const raw = katex.renderToString(source, {
      displayMode: false,
      throwOnError: false,
      strict: 'ignore',
      trust: false,
    })
    return DOMPurify.sanitize(raw, {
      USE_PROFILES: { html: true, mathMl: true },
    }) as string
  } catch (error: unknown) {
    console.warn('行内公式渲染失败：', error)
    return ''
  }
})

/**
 * 打开行内公式编辑浮层并聚焦输入框。
 */
async function openEditor(): Promise<void> {
  editing.value = true
  await nextTick()
  inputRef.value?.focus()
  inputRef.value?.select()
}

/**
 * 关闭行内公式编辑浮层。
 */
function closeEditor(): void {
  editing.value = false
}

/**
 * 同步 LaTeX 输入值。
 *
 * @param event 原生输入事件
 */
function onInput(event: Event): void {
  const target = event.target as HTMLInputElement
  props.updateAttributes({ latex: target.value })
}

/**
 * 处理键盘快捷键：`Enter` / `Escape` 确认并关闭。
 *
 * @param event 键盘事件
 */
function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Enter' || event.key === 'Escape') {
    event.preventDefault()
    closeEditor()
  }
}

/**
 * 删除当前行内公式节点。
 */
function removeNode(): void {
  editing.value = false
  props.deleteNode()
}

/**
 * 点击组件外部时自动收起编辑浮层。
 *
 * @param event 鼠标按下事件
 */
function handleDocumentMouseDown(event: MouseEvent): void {
  if (!editing.value) return
  const el = rootRef.value?.$el as HTMLElement | undefined
  if (el && event.target instanceof Node && !el.contains(event.target)) {
    editing.value = false
  }
}

onMounted(() => {
  document.addEventListener('mousedown', handleDocumentMouseDown)
})

onBeforeUnmount(() => {
  document.removeEventListener('mousedown', handleDocumentMouseDown)
})
</script>

<template>
  <NodeViewWrapper
    ref="rootRef"
    as="span"
    class="zg-ve-math-inline"
    :class="{ 'is-selected': selected, 'is-editing': editing }"
  >
    <span
      class="zg-ve-math-inline-chip"
      contenteditable="false"
      title="点击编辑行内公式"
      @click.stop="openEditor"
    >
      <!-- eslint-disable-next-line vue/no-v-html -->
      <span v-if="renderedHtml" v-html="renderedHtml" />
      <span v-else class="zg-ve-math-inline-placeholder">公式</span>
    </span>

    <span
      v-if="editing"
      class="zg-ve-math-inline-popover"
      contenteditable="false"
      data-node-control="true"
    >
      <input
        ref="inputRef"
        type="text"
        class="zg-ve-mini-input is-mono"
        :value="latex"
        placeholder="输入 LaTeX，如 \alpha + \beta"
        aria-label="行内 LaTeX 公式源码"
        @input="onInput"
        @keydown="onKeydown"
      />
      <button
        type="button"
        class="zg-ve-icon-action is-accent"
        title="完成"
        aria-label="完成编辑"
        @click="closeEditor"
      >
        <Check :size="13" />
      </button>
      <button
        type="button"
        class="zg-ve-icon-action is-danger"
        title="删除公式"
        aria-label="删除公式"
        @click="removeNode"
      >
        <Trash2 :size="13" />
      </button>
    </span>
  </NodeViewWrapper>
</template>
