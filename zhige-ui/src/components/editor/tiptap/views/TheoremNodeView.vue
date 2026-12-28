<script setup lang="ts">
/**
 * 定理容器（`::: theorem 标题`）Vue NodeView 组件。
 * 视觉上复用 `.zg-theorem` 学术卡片样式，支持原地编辑标题与内部富文本（含嵌套 `::: right` 署名）。
 */
import { computed } from 'vue'
import { NodeViewContent, NodeViewWrapper, nodeViewProps } from '@tiptap/vue-3'
import { BookOpen, Trash2 } from 'lucide-vue-next'

const props = defineProps(nodeViewProps)

/** 当前定理标题 */
const title = computed<string>(() => String(props.node.attrs.title ?? ''))

/**
 * 更新定理标题属性。
 *
 * @param event 原生输入事件
 */
function onTitleInput(event: Event): void {
  const target = event.target as HTMLInputElement
  props.updateAttributes({ title: target.value })
}

/**
 * 删除当前定理块节点。
 */
function removeBlock(): void {
  props.deleteNode()
}
</script>

<template>
  <NodeViewWrapper
    as="div"
    class="zg-theorem custom-block theorem zg-ve-theorem"
    :class="{ 'is-selected': selected }"
  >
    <div
      class="zg-ve-theorem-header"
      contenteditable="false"
      data-node-control="true"
    >
      <BookOpen :size="15" class="zg-ve-theorem-icon" />
      <input
        type="text"
        class="zg-ve-theorem-title-input"
        :value="title"
        placeholder="输入定理标题…"
        aria-label="定理标题"
        @input="onTitleInput"
      />
      <div class="zg-ve-node-actions">
        <button
          type="button"
          class="zg-ve-icon-action is-danger"
          title="删除定理块"
          aria-label="删除定理块"
          @click="removeBlock"
        >
          <Trash2 :size="13" />
        </button>
      </div>
    </div>

    <NodeViewContent class="zg-ve-node-content" />
  </NodeViewWrapper>
</template>
