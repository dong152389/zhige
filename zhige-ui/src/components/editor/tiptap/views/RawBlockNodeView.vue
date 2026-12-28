<script setup lang="ts">
/**
 * 复杂扩展兜底原子块（`::: code-group`、`::: cardList`、`::: cardImgList`）Vue NodeView 组件。
 * 常态复用全站 `renderMarkdown`（内部强制 `html: false` + DOMPurify 严格白名单清洗）进行实时可视化预览，
 * 支持在卡片内交互切换 code-group 标签页，点击「编辑源码」原地展开文本框编辑并零损耗回写原始 Markdown。
 */
import { computed, ref } from 'vue'
import { NodeViewWrapper, nodeViewProps } from '@tiptap/vue-3'
import { Code2, Eye, Layers, LayoutGrid, Trash2 } from 'lucide-vue-next'
import { renderMarkdown } from '@/markdown/renderer'
import type { RawBlockType } from '../constants'

const props = defineProps(nodeViewProps)

/** 是否处于源码编辑态 */
const editing = ref(false)
/** 当前编辑中的源码草稿 */
const draftMarkdown = ref(String(props.node.attrs.rawMarkdown ?? ''))

/** 当前块类型标识 */
const blockType = computed<RawBlockType>(() => {
  const val = String(props.node.attrs.blockType ?? 'code-group')
  if (val === 'cardList' || val === 'cardImgList') return val
  return 'code-group'
})

/** 类型中文徽章标签 */
const blockTypeLabel = computed<string>(() => {
  if (blockType.value === 'cardList') return '卡片列表'
  if (blockType.value === 'cardImgList') return '图文卡片列表'
  return '多标签代码组'
})

/** 当前存储的原始 Markdown */
const rawMarkdown = computed<string>(() => String(props.node.attrs.rawMarkdown ?? ''))

/** 经 `renderMarkdown` 管线（DOMPurify 已清洗）产出的预览 HTML */
const previewHtml = computed<string>(() => {
  const source = rawMarkdown.value.trim()
  if (!source) return ''
  return renderMarkdown(source).html
})

/**
 * 切换预览与源码编辑状态。
 */
function toggleEditing(): void {
  if (editing.value) {
    props.updateAttributes({ rawMarkdown: draftMarkdown.value.replace(/\r?\n$/, '') })
    editing.value = false
  } else {
    draftMarkdown.value = rawMarkdown.value
    editing.value = true
  }
}

/**
 * 源码输入时实时同步属性（保存时零损耗序列化）。
 */
function onDraftInput(): void {
  props.updateAttributes({ rawMarkdown: draftMarkdown.value.replace(/\r?\n$/, '') })
}

/**
 * 处理预览区内的交互点击：
 * - 允许在编辑态直接切换 `code-group` 标签页；
 * - 阻止卡片链接在编辑态直接跳转导致离开当前笔记。
 *
 * @param event 点击事件
 */
function handlePreviewClick(event: MouseEvent): void {
  const target = event.target as HTMLElement | null
  if (!target) return

  const tabBtn = target.closest<HTMLButtonElement>('.zg-code-group-tab')
  if (tabBtn) {
    event.preventDefault()
    const group = tabBtn.closest('.zg-code-group')
    const tabIndex = tabBtn.dataset.tabIndex
    if (!group || tabIndex === undefined) return
    group.querySelectorAll('.zg-code-group-tab').forEach((btn) => {
      const active = (btn as HTMLElement).dataset.tabIndex === tabIndex
      btn.classList.toggle('is-active', active)
      btn.setAttribute('aria-selected', active ? 'true' : 'false')
    })
    group.querySelectorAll('.zg-code-group-panel').forEach((panel) => {
      const active = (panel as HTMLElement).dataset.tabIndex === tabIndex
      panel.classList.toggle('is-active', active)
    })
    return
  }

  const link = target.closest('a')
  if (link) {
    event.preventDefault()
  }
}

/**
 * 删除当前复杂扩展块。
 */
function removeBlock(): void {
  props.deleteNode()
}
</script>

<template>
  <NodeViewWrapper
    as="div"
    class="zg-ve-raw-block"
    :class="{ 'is-selected': selected, 'is-editing': editing }"
  >
    <div
      class="zg-ve-atom-bar"
      contenteditable="false"
      data-node-control="true"
    >
      <div class="zg-ve-atom-label">
        <Layers v-if="blockType === 'code-group'" :size="13" />
        <LayoutGrid v-else :size="13" />
        <span>{{ blockTypeLabel }}</span>
        <code class="zg-ve-raw-syntax">::: {{ blockType }}</code>
      </div>

      <div class="zg-ve-atom-actions">
        <button
          type="button"
          class="zg-ve-pill-btn is-accent"
          @click="toggleEditing"
        >
          <Eye v-if="editing" :size="12" />
          <Code2 v-else :size="12" />
          <span>{{ editing ? '完成预览' : '编辑源码' }}</span>
        </button>
        <button
          type="button"
          class="zg-ve-icon-action is-danger"
          title="删除此块"
          aria-label="删除此块"
          @click="removeBlock"
        >
          <Trash2 :size="13" />
        </button>
      </div>
    </div>

    <div
      class="zg-ve-raw-preview"
      contenteditable="false"
      data-node-control="true"
      @click="handlePreviewClick"
    >
      <!-- eslint-disable-next-line vue/no-v-html -->
      <div v-if="previewHtml" v-html="previewHtml" />
      <div v-else class="zg-ve-math-empty">暂无可预览内容，请点击「编辑源码」填写。</div>
    </div>

    <div
      v-if="editing"
      class="zg-ve-source-panel"
      contenteditable="false"
      data-node-control="true"
    >
      <textarea
        v-model="draftMarkdown"
        class="zg-ve-source-textarea"
        rows="9"
        spellcheck="false"
        :aria-label="`${blockTypeLabel} Markdown 源码`"
        @input="onDraftInput"
      />
      <div class="zg-ve-source-tip">此块以原始 Markdown 无损保存，可直接编辑内部 YAML 或代码块。</div>
    </div>
  </NodeViewWrapper>
</template>
