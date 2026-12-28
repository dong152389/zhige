<script setup lang="ts">
/**
 * 块级 KaTeX 数学公式（`$$...$$`）Vue NodeView 组件。
 * 常态展示经 DOMPurify 清洗的 KaTeX 渲染结果，点击块即可原地展开 LaTeX 源码输入框实时预览。
 */
import { computed, nextTick, ref, watch } from 'vue'
import { NodeViewWrapper, nodeViewProps } from '@tiptap/vue-3'
import katex from 'katex'
import DOMPurify from 'dompurify'
import { Check, Sigma, Trash2 } from 'lucide-vue-next'

const props = defineProps(nodeViewProps)

/** 是否处于源码编辑展开态 */
const editing = ref(false)
/** 输入框 DOM 引用 */
const textareaRef = ref<HTMLTextAreaElement | null>(null)
/** 当前节点 LaTeX 公式源码 */
const latex = computed<string>(() => String(props.node.attrs.latex ?? ''))

/** 经过 KaTeX 渲染并由 DOMPurify 清洗的安全 HTML */
const renderedHtml = computed<string>(() => {
  const source = latex.value.trim()
  if (!source) return ''
  try {
    const raw = katex.renderToString(source, {
      displayMode: true,
      throwOnError: false,
      strict: 'ignore',
      trust: false,
    })
    return DOMPurify.sanitize(raw, {
      USE_PROFILES: { html: true, mathMl: true },
    }) as string
  } catch (error: unknown) {
    console.warn('块级公式渲染失败：', error)
    return ''
  }
})

/**
 * 展开源码编辑框并自动聚焦。
 */
async function openEditor(): Promise<void> {
  editing.value = true
  await nextTick()
  textareaRef.value?.focus()
}

/**
 * 收起源码编辑框。
 */
function closeEditor(): void {
  editing.value = false
}

/**
 * 更新公式 LaTeX 属性。
 *
 * @param event 原生输入事件
 */
function onInput(event: Event): void {
  const target = event.target as HTMLTextAreaElement
  props.updateAttributes({ latex: target.value })
}

/**
 * 处理源码编辑快捷键：`Esc` 或 `Cmd/Ctrl+Enter` 完成编辑并收起。
 *
 * @param event 键盘事件
 */
function onKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' || ((event.metaKey || event.ctrlKey) && event.key === 'Enter')) {
    event.preventDefault()
    closeEditor()
  }
}

/**
 * 删除当前块级公式节点。
 */
function removeBlock(): void {
  props.deleteNode()
}

watch(editing, async (val) => {
  if (val) {
    await nextTick()
    textareaRef.value?.focus()
  }
})
</script>

<template>
  <NodeViewWrapper
    as="div"
    class="zg-math-block zg-ve-math-block"
    :class="{ 'is-selected': selected, 'is-editing': editing }"
  >
    <div
      class="zg-ve-floating-bar"
      contenteditable="false"
      data-node-control="true"
    >
      <button
        type="button"
        class="zg-ve-pill-btn is-accent"
        @click="editing ? closeEditor() : openEditor()"
      >
        <Check v-if="editing" :size="12" />
        <Sigma v-else :size="12" />
        <span>{{ editing ? '完成' : '编辑公式' }}</span>
      </button>
      <button
        type="button"
        class="zg-ve-icon-action is-danger"
        title="删除公式块"
        aria-label="删除公式块"
        @click="removeBlock"
      >
        <Trash2 :size="13" />
      </button>
    </div>

    <div
      class="zg-ve-math-preview"
      contenteditable="false"
      title="点击编辑 LaTeX 公式"
      @click="!editing && openEditor()"
    >
      <!-- eslint-disable-next-line vue/no-v-html -->
      <div v-if="renderedHtml" v-html="renderedHtml" />
      <div v-else class="zg-ve-math-empty">点击输入 LaTeX 块级公式…</div>
    </div>

    <div
      v-if="editing"
      class="zg-ve-source-panel is-compact"
      contenteditable="false"
      data-node-control="true"
    >
      <textarea
        ref="textareaRef"
        class="zg-ve-source-textarea"
        :value="latex"
        rows="3"
        spellcheck="false"
        placeholder="例如：E = mc^2 或 \sum_{i=1}^{n} i = \frac{n(n+1)}{2}"
        aria-label="块级 LaTeX 公式源码"
        @input="onInput"
        @keydown="onKeydown"
      />
      <div class="zg-ve-source-tip">按 Esc 或 Cmd/Ctrl + Enter 完成编辑</div>
    </div>
  </NodeViewWrapper>
</template>
