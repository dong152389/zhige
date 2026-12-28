<script setup lang="ts">
/**
 * 增强代码块（CodeBlock）Vue NodeView 组件。
 * 视觉上复用 `.zg-code-card` 圆角卡片风格，头部支持语言输入/选择、文件名标签 `[label]`、
 * 高亮行 `{1,3-5}` 配置、一键复制与删除块；正文区保持纯净 ProseMirror 文本编辑体验。
 */
import { computed, onBeforeUnmount, ref } from 'vue'
import { NodeViewContent, NodeViewWrapper, nodeViewProps } from '@tiptap/vue-3'
import { Check, Copy, Trash2 } from 'lucide-vue-next'
import { CODE_LANGUAGE_OPTIONS } from '../constants'

const props = defineProps(nodeViewProps)

/** 每个代码块实例独立的 datalist ID，避免 DOM ID 冲突 */
const datalistId = `zg-code-lang-${Math.random().toString(36).slice(2, 9)}`
/** 复制成功状态标记 */
const copied = ref(false)
/** 复制状态复位定时器句柄 */
let copyTimer: number | null = null

/** 当前代码语言 */
const language = computed<string>(() => String(props.node.attrs.language ?? ''))
/** 当前文件名/标签 */
const label = computed<string>(() => String(props.node.attrs.label ?? ''))
/** 当前高亮行规格 */
const highlightLines = computed<string>(() => String(props.node.attrs.highlightLines ?? ''))
/** 绑定至 `<code>` 元素的语义语言类名 */
const codeLangClass = computed<string>(() =>
  language.value ? `language-${language.value}` : 'language-plaintext',
)

/**
 * 更新代码块语言属性。
 *
 * @param event 输入事件
 */
function onLanguageInput(event: Event): void {
  const target = event.target as HTMLInputElement
  const value = target.value.trim().toLowerCase()
  props.updateAttributes({ language: value || null })
}

/**
 * 更新代码块文件名标签属性。
 *
 * @param event 输入事件
 */
function onLabelInput(event: Event): void {
  const target = event.target as HTMLInputElement
  props.updateAttributes({ label: target.value })
}

/**
 * 更新代码块高亮行规格属性（例如 `1,3-5`）。
 *
 * @param event 输入事件
 */
function onHighlightInput(event: Event): void {
  const target = event.target as HTMLInputElement
  const cleaned = target.value.replace(/^\{|\}$/g, '')
  props.updateAttributes({ highlightLines: cleaned })
}

/**
 * 复制当前代码块完整纯文本内容。
 */
async function copyCode(): Promise<void> {
  const text = props.node.textContent ?? ''
  try {
    await navigator.clipboard.writeText(text)
    copied.value = true
    if (copyTimer !== null) window.clearTimeout(copyTimer)
    copyTimer = window.setTimeout(() => {
      copied.value = false
      copyTimer = null
    }, 1600)
  } catch (error: unknown) {
    console.warn('复制代码块内容失败：', error)
  }
}

/**
 * 删除当前代码块节点。
 */
function removeBlock(): void {
  props.deleteNode()
}

onBeforeUnmount(() => {
  if (copyTimer !== null) {
    window.clearTimeout(copyTimer)
    copyTimer = null
  }
})
</script>

<template>
  <NodeViewWrapper
    as="div"
    class="zg-code-card code-card zg-ve-code-card"
    :class="{ 'is-selected': selected }"
  >
    <div
      class="code-card-header zg-ve-code-header"
      contenteditable="false"
      data-node-control="true"
    >
      <div class="zg-ve-code-meta">
        <input
          type="text"
          class="zg-ve-code-input is-lang"
          :list="datalistId"
          :value="language"
          placeholder="语言"
          aria-label="代码语言"
          @input="onLanguageInput"
        />
        <datalist :id="datalistId">
          <option
            v-for="opt in CODE_LANGUAGE_OPTIONS"
            :key="opt.value || 'plain'"
            :value="opt.value"
          >
            {{ opt.label }}
          </option>
        </datalist>

        <input
          type="text"
          class="zg-ve-code-input is-label"
          :value="label"
          placeholder="[文件名]"
          aria-label="代码块文件名或标签"
          @input="onLabelInput"
        />

        <input
          type="text"
          class="zg-ve-code-input is-lines"
          :value="highlightLines"
          placeholder="{高亮行}"
          title="输入高亮行号，例如：1,3-5"
          aria-label="高亮行号"
          @input="onHighlightInput"
        />
      </div>

      <div class="zg-ve-code-actions">
        <button
          type="button"
          class="zg-ve-code-btn"
          :class="{ 'is-copied': copied }"
          aria-label="复制代码"
          @click="copyCode"
        >
          <Check v-if="copied" :size="12" />
          <Copy v-else :size="12" />
          <span>{{ copied ? '已复制' : '复制' }}</span>
        </button>
        <button
          type="button"
          class="zg-ve-icon-action is-danger"
          title="删除代码块"
          aria-label="删除代码块"
          @click="removeBlock"
        >
          <Trash2 :size="13" />
        </button>
      </div>
    </div>

    <pre class="zg-ve-code-pre"><NodeViewContent as="code" :class="codeLangClass" /></pre>

    <div class="zg-ve-code-hint" contenteditable="false" data-node-control="true">
      <span>Tab 缩进 · Cmd/Ctrl + Enter 跳出代码块</span>
      <span v-if="highlightLines" class="zg-ve-highlight-badge">高亮行：{{ highlightLines }}</span>
    </div>
  </NodeViewWrapper>
</template>
