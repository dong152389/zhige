<script setup lang="ts">
/**
 * Mermaid 图表原子块 Vue NodeView 组件。
 * 复用全站 `src/markdown/mermaid.ts` 中的 `renderMermaidBlocks` 进行安全渲染（DOMPurify 清洗 SVG），
 * 响应亮/暗主题即时重绘，支持点击图表展开源码编辑、切换常用模板与删除块。
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { NodeViewWrapper, nodeViewProps } from '@tiptap/vue-3'
import { Code2, Eye, Trash2, Workflow } from 'lucide-vue-next'
import { renderMermaidBlocks } from '@/markdown/mermaid'
import { useThemeStore } from '@/stores/theme'
import { MERMAID_TEMPLATES, type MermaidTemplate } from '../constants'

const props = defineProps(nodeViewProps)
const themeStore = useThemeStore()

/** 图表预览容器 DOM 引用 */
const previewHostRef = ref<HTMLElement | null>(null)
/** 是否展开源码编辑框 */
const editing = ref(false)
/** 本地编辑中的源码草稿（防抖同步至节点属性） */
const draftCode = ref(String(props.node.attrs.code ?? ''))
/** 防抖同步定时器句柄 */
let syncTimer: number | null = null
/** 渲染版本计数器，用于丢弃过期的异步渲染结果 */
let renderSeq = 0

/** 当前节点保存的 Mermaid 源码 */
const nodeCode = computed<string>(() => String(props.node.attrs.code ?? ''))

/**
 * 将 UTF-8 字符串编码为 Base64，匹配 `renderMermaidBlocks` 的 `data-mermaid` 约定。
 *
 * @param raw 原始 UTF-8 Mermaid 源码
 * @returns Base64 字符串
 */
function encodeUtf8Base64(raw: string): string {
  const bytes = new TextEncoder().encode(raw)
  let binary = ''
  for (let i = 0; i < bytes.length; i += 1) {
    binary += String.fromCharCode(bytes[i]!)
  }
  return btoa(binary)
}

/**
 * 触发当前图表的异步 SVG 渲染。
 *
 * @param source 待渲染的 Mermaid 源码
 */
async function triggerRender(source: string): Promise<void> {
  await nextTick()
  const host = previewHostRef.value
  if (!host) return
  const target = host.querySelector<HTMLElement>('.zg-mermaid[data-mermaid]')
  if (!target) return

  const trimmed = source.trim()
  if (!trimmed) {
    target.innerHTML = '<div class="zg-mermaid-loading">请输入 Mermaid 图表代码…</div>'
    delete target.dataset.renderedTheme
    return
  }

  renderSeq += 1
  const currentSeq = renderSeq
  target.dataset.mermaid = encodeUtf8Base64(trimmed)
  delete target.dataset.renderedTheme
  await renderMermaidBlocks(host, themeStore.isDark, () => currentSeq !== renderSeq)
}

/**
 * 立即将本地草稿同步至 ProseMirror 节点属性。
 */
function flushDraft(): void {
  if (syncTimer !== null) {
    window.clearTimeout(syncTimer)
    syncTimer = null
  }
  if (draftCode.value !== nodeCode.value) {
    props.updateAttributes({ code: draftCode.value })
  }
}

/**
 * 源码输入处理：260ms 防抖更新节点属性与图表预览。
 */
function onDraftInput(): void {
  if (syncTimer !== null) {
    window.clearTimeout(syncTimer)
  }
  syncTimer = window.setTimeout(() => {
    syncTimer = null
    props.updateAttributes({ code: draftCode.value })
  }, 260)
}

/**
 * 切换源码编辑面板展开状态。
 */
function toggleEditing(): void {
  if (editing.value) {
    flushDraft()
    editing.value = false
  } else {
    draftCode.value = nodeCode.value
    editing.value = true
  }
}

/**
 * 应用内置 Mermaid 图表模板。
 *
 * @param tpl 目标模板定义
 */
function applyTemplate(tpl: MermaidTemplate): void {
  draftCode.value = tpl.code
  props.updateAttributes({ code: tpl.code })
}

/**
 * 删除当前 Mermaid 图表节点。
 */
function removeBlock(): void {
  if (syncTimer !== null) {
    window.clearTimeout(syncTimer)
    syncTimer = null
  }
  props.deleteNode()
}

watch(nodeCode, (next) => {
  if (!editing.value && next !== draftCode.value) {
    draftCode.value = next
  }
  void triggerRender(next)
})

watch(
  () => themeStore.isDark,
  () => {
    void triggerRender(nodeCode.value)
  },
)

onMounted(() => {
  void triggerRender(nodeCode.value)
})

onBeforeUnmount(() => {
  if (syncTimer !== null) {
    if (editing.value && draftCode.value !== nodeCode.value && !props.editor.isDestroyed) {
      try {
        flushDraft()
      } catch (error: unknown) {
        console.warn('Mermaid 图表卸载前同步草稿失败：', error)
      }
    } else {
      window.clearTimeout(syncTimer)
      syncTimer = null
    }
  }
  renderSeq += 1
})
</script>

<template>
  <NodeViewWrapper
    as="div"
    class="zg-ve-mermaid-card"
    :class="{ 'is-selected': selected, 'is-editing': editing }"
  >
    <div
      class="zg-ve-atom-bar"
      contenteditable="false"
      data-node-control="true"
    >
      <div class="zg-ve-atom-label">
        <Workflow :size="13" />
        <span>Mermaid 图表</span>
      </div>

      <div class="zg-ve-atom-actions">
        <template v-if="editing">
          <button
            v-for="tpl in MERMAID_TEMPLATES"
            :key="tpl.id"
            type="button"
            class="zg-ve-pill-btn"
            @click="applyTemplate(tpl)"
          >
            {{ tpl.label }}
          </button>
        </template>

        <button
          type="button"
          class="zg-ve-pill-btn is-accent"
          @click="toggleEditing"
        >
          <Eye v-if="editing" :size="12" />
          <Code2 v-else :size="12" />
          <span>{{ editing ? '收起源码' : '编辑源码' }}</span>
        </button>

        <button
          type="button"
          class="zg-ve-icon-action is-danger"
          title="删除图表"
          aria-label="删除图表"
          @click="removeBlock"
        >
          <Trash2 :size="13" />
        </button>
      </div>
    </div>

    <!-- 图表实时预览区（复用全站 mermaid.ts，已含 DOMPurify 清洗） -->
    <div
      ref="previewHostRef"
      class="zg-ve-mermaid-preview"
      contenteditable="false"
      title="点击展开或收起 Mermaid 源码"
      @click="!editing && toggleEditing()"
    >
      <div class="zg-mermaid" data-mermaid="">
        <div class="zg-mermaid-loading">正在渲染 Mermaid 图表…</div>
      </div>
    </div>

    <!-- 可展开的源码编辑区 -->
    <div
      v-if="editing"
      class="zg-ve-source-panel"
      contenteditable="false"
      data-node-control="true"
    >
      <textarea
        v-model="draftCode"
        class="zg-ve-source-textarea"
        rows="7"
        spellcheck="false"
        placeholder="输入 Mermaid 语法，例如 flowchart LR ..."
        aria-label="Mermaid 源码"
        @input="onDraftInput"
        @blur="flushDraft"
      />
    </div>
  </NodeViewWrapper>
</template>
