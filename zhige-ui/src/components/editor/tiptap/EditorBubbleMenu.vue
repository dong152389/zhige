<script setup lang="ts">
/**
 * 选中文本悬浮工具条（BubbleMenu）。
 * 基于 `@tiptap/vue-3/menus` 实现，仅在选中非空文本且不在代码块内时浮现，
 * 提供加粗、斜体、删除线、行内代码、高亮、行内公式、链接（内联编辑）及标题/正文切换。
 */
import { nextTick, ref } from 'vue'
import type { Editor as CoreEditor } from '@tiptap/core'
import type { Editor } from '@tiptap/vue-3'
import { BubbleMenu } from '@tiptap/vue-3/menus'
import { NodeSelection } from '@tiptap/pm/state'
import {
  Bold,
  Check,
  Code,
  Heading2,
  Heading3,
  Highlighter,
  Italic,
  Link2,
  Pilcrow,
  Sigma,
  Strikethrough,
  Unlink,
} from 'lucide-vue-next'

const props = defineProps<{
  /** 当前 Tiptap 编辑器实例 */
  editor: Editor
}>()

/** 是否展开链接编辑内联输入 */
const linkMode = ref(false)
/** 链接 URL 输入草稿 */
const linkUrl = ref('')
/** 链接输入框引用 */
const linkInputRef = ref<HTMLInputElement | null>(null)

/**
 * 控制悬浮工具条显示时机：仅在非空文本选区、非代码块及非原子节点选中时展示。
 *
 * @param ctx BubbleMenu 提供的上下文参数
 * @returns 是否应当展示
 */
function shouldShow(ctx: {
  editor: CoreEditor
  state: CoreEditor['state']
  from: number
  to: number
}): boolean {
  const { editor, state, from, to } = ctx
  if (!editor.isEditable) return false
  if (from === to) {
    linkMode.value = false
    return false
  }
  if (state.selection instanceof NodeSelection) return false
  if (editor.isActive('codeBlock')) return false
  return true
}

/**
 * 打开内联链接输入模式并预填当前链接地址。
 */
async function openLinkInput(): Promise<void> {
  const prevHref = String(props.editor.getAttributes('link').href ?? '')
  linkUrl.value = prevHref
  linkMode.value = true
  await nextTick()
  linkInputRef.value?.focus()
  linkInputRef.value?.select()
}

/**
 * 应用链接或移除空链接（阻止 `javascript:` 等危险协议）。
 */
function applyLink(): void {
  const trimmed = linkUrl.value.trim()
  if (!trimmed) {
    props.editor.chain().focus().extendMarkRange('link').unsetLink().run()
    linkMode.value = false
    return
  }
  const safeHref = /^(?:https?:\/\/|\/|#)/i.test(trimmed)
    ? trimmed
    : `https://${trimmed}`
  props.editor.chain().focus().extendMarkRange('link').setLink({ href: safeHref }).run()
  linkMode.value = false
}

/**
 * 移除当前选区上的链接标记。
 */
function removeLink(): void {
  props.editor.chain().focus().extendMarkRange('link').unsetLink().run()
  linkMode.value = false
}

/**
 * 将当前选中文本包裹为行内 KaTeX 公式节点。
 */
function convertToInlineMath(): void {
  const { from, to } = props.editor.state.selection
  const text = props.editor.state.doc.textBetween(from, to, ' ').trim()
  props.editor
    .chain()
    .focus()
    .insertContentAt({ from, to }, {
      type: 'zhigeMathInline',
      attrs: { latex: text || 'x' },
    })
    .run()
}

/**
 * 处理链接输入框快捷键：`Enter` 提交、`Esc` 取消。
 *
 * @param event 键盘事件
 */
function onLinkKeydown(event: KeyboardEvent): void {
  if (event.key === 'Enter') {
    event.preventDefault()
    applyLink()
  } else if (event.key === 'Escape') {
    event.preventDefault()
    linkMode.value = false
    props.editor.commands.focus()
  }
}
</script>

<template>
  <BubbleMenu
    :editor="editor"
    plugin-key="zg-bubble-menu"
    :should-show="shouldShow"
    :options="{ placement: 'top', offset: 8, flip: true, shift: true }"
  >
    <div class="zg-ve-bubble" @mousedown.prevent>
      <template v-if="!linkMode">
        <button
          type="button"
          class="zg-ve-bubble-btn"
          :class="{ 'is-active': editor.isActive('heading', { level: 2 }) }"
          title="转为二级标题"
          aria-label="转为二级标题"
          @click="editor.chain().focus().toggleHeading({ level: 2 }).run()"
        >
          <Heading2 :size="14" />
        </button>
        <button
          type="button"
          class="zg-ve-bubble-btn"
          :class="{ 'is-active': editor.isActive('heading', { level: 3 }) }"
          title="转为三级标题"
          aria-label="转为三级标题"
          @click="editor.chain().focus().toggleHeading({ level: 3 }).run()"
        >
          <Heading3 :size="14" />
        </button>
        <button
          type="button"
          class="zg-ve-bubble-btn"
          :class="{ 'is-active': editor.isActive('paragraph') }"
          title="转为正文"
          aria-label="转为正文"
          @click="editor.chain().focus().setParagraph().run()"
        >
          <Pilcrow :size="14" />
        </button>

        <span class="zg-ve-bubble-sep" />

        <button
          type="button"
          class="zg-ve-bubble-btn"
          :class="{ 'is-active': editor.isActive('bold') }"
          title="加粗"
          aria-label="加粗"
          @click="editor.chain().focus().toggleBold().run()"
        >
          <Bold :size="14" />
        </button>
        <button
          type="button"
          class="zg-ve-bubble-btn"
          :class="{ 'is-active': editor.isActive('italic') }"
          title="斜体"
          aria-label="斜体"
          @click="editor.chain().focus().toggleItalic().run()"
        >
          <Italic :size="14" />
        </button>
        <button
          type="button"
          class="zg-ve-bubble-btn"
          :class="{ 'is-active': editor.isActive('strike') }"
          title="删除线"
          aria-label="删除线"
          @click="editor.chain().focus().toggleStrike().run()"
        >
          <Strikethrough :size="14" />
        </button>
        <button
          type="button"
          class="zg-ve-bubble-btn"
          :class="{ 'is-active': editor.isActive('code') }"
          title="行内代码"
          aria-label="行内代码"
          @click="editor.chain().focus().toggleCode().run()"
        >
          <Code :size="14" />
        </button>
        <button
          type="button"
          class="zg-ve-bubble-btn"
          :class="{ 'is-active': editor.isActive('highlight') }"
          title="高亮标记"
          aria-label="高亮标记"
          @click="editor.chain().focus().toggleHighlight().run()"
        >
          <Highlighter :size="14" />
        </button>
        <button
          type="button"
          class="zg-ve-bubble-btn"
          title="转为行内公式"
          aria-label="转为行内公式"
          @click="convertToInlineMath"
        >
          <Sigma :size="14" />
        </button>

        <span class="zg-ve-bubble-sep" />

        <button
          type="button"
          class="zg-ve-bubble-btn"
          :class="{ 'is-active': editor.isActive('link') }"
          title="添加或编辑链接"
          aria-label="添加或编辑链接"
          @click="openLinkInput"
        >
          <Link2 :size="14" />
        </button>
      </template>

      <template v-else>
        <input
          ref="linkInputRef"
          v-model="linkUrl"
          type="url"
          class="zg-ve-bubble-link-input"
          placeholder="https://..."
          aria-label="链接地址"
          @mousedown.stop
          @keydown="onLinkKeydown"
        />
        <button
          type="button"
          class="zg-ve-bubble-btn is-accent"
          title="应用链接"
          aria-label="应用链接"
          @click="applyLink"
        >
          <Check :size="14" />
        </button>
        <button
          v-if="editor.isActive('link')"
          type="button"
          class="zg-ve-bubble-btn is-danger"
          title="移除链接"
          aria-label="移除链接"
          @click="removeLink"
        >
          <Unlink :size="14" />
        </button>
      </template>
    </div>
  </BubbleMenu>
</template>
