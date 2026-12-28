<script setup lang="ts">
/**
 * 折叠详情容器（`::: details 标题`）Vue NodeView 组件。
 * 折叠态仅在编辑态组件本地维护，默认展开便于直接编写；使用 `v-show` 保持 ProseMirror contentDOM 始终挂载。
 */
import { computed, ref } from 'vue'
import { NodeViewContent, NodeViewWrapper, nodeViewProps } from '@tiptap/vue-3'
import { ChevronRight, Trash2 } from 'lucide-vue-next'

const props = defineProps(nodeViewProps)

/** 编辑态展开/收起状态（默认展开便于直接编辑内容） */
const isOpen = ref(true)

/** 当前标题文本 */
const title = computed<string>(() => String(props.node.attrs.title ?? ''))

/**
 * 切换折叠块展开或收起状态。
 */
function toggleOpen(): void {
  isOpen.value = !isOpen.value
}

/**
 * 更新折叠详情标题。
 *
 * @param event 原生输入事件
 */
function onTitleInput(event: Event): void {
  const target = event.target as HTMLInputElement
  props.updateAttributes({ title: target.value })
}

/**
 * 删除当前折叠详情节点。
 */
function removeBlock(): void {
  props.deleteNode()
}
</script>

<template>
  <NodeViewWrapper
    as="div"
    class="zg-details zg-callout zg-callout-details custom-block details zg-ve-details"
    :class="{ 'is-open': isOpen, 'is-selected': selected }"
  >
    <div
      class="zg-ve-details-header"
      contenteditable="false"
      data-node-control="true"
    >
      <button
        type="button"
        class="zg-ve-details-toggle"
        :class="{ 'is-open': isOpen }"
        :aria-label="isOpen ? '收起详情' : '展开详情'"
        @click="toggleOpen"
      >
        <ChevronRight :size="15" />
      </button>

      <input
        type="text"
        class="zg-ve-details-title-input"
        :value="title"
        placeholder="点击输入折叠标题…"
        aria-label="折叠块标题"
        @input="onTitleInput"
      />

      <div class="zg-ve-node-actions">
        <button
          type="button"
          class="zg-ve-icon-action is-danger"
          title="删除折叠块"
          aria-label="删除折叠块"
          @click="removeBlock"
        >
          <Trash2 :size="13" />
        </button>
      </div>
    </div>

    <div v-show="isOpen" class="details-body zg-ve-details-body">
      <NodeViewContent />
    </div>
  </NodeViewWrapper>
</template>
