<script setup lang="ts">
/**
 * 对齐布局容器（`::: left / center / right / justify`）Vue NodeView 组件。
 * 编辑态保留轻量边框与悬停控制胶囊，可一键切换对齐方向或删除容器。
 */
import { computed } from 'vue'
import { NodeViewContent, NodeViewWrapper, nodeViewProps } from '@tiptap/vue-3'
import {
  AlignCenter,
  AlignJustify,
  AlignLeft,
  AlignRight,
  Trash2,
} from 'lucide-vue-next'
import type { AlignDirection } from '../constants'

const props = defineProps(nodeViewProps)

/** 当前对齐方向 */
const align = computed<AlignDirection>(() => {
  const val = String(props.node.attrs.align ?? 'center')
  if (val === 'left' || val === 'center' || val === 'right' || val === 'justify') {
    return val
  }
  return 'center'
})

/**
 * 切换容器对齐方向。
 *
 * @param next 目标对齐方向
 */
function setAlign(next: AlignDirection): void {
  props.updateAttributes({ align: next })
}

/**
 * 删除当前对齐容器节点。
 */
function removeBlock(): void {
  props.deleteNode()
}
</script>

<template>
  <NodeViewWrapper
    as="div"
    class="zg-layout zg-ve-align"
    :class="[`zg-layout-${align}`, { 'is-selected': selected }]"
  >
    <div
      class="zg-ve-floating-bar is-align"
      contenteditable="false"
      data-node-control="true"
    >
      <button
        type="button"
        class="zg-ve-icon-action"
        :class="{ 'is-active': align === 'left' }"
        title="左对齐"
        aria-label="左对齐"
        @click="setAlign('left')"
      >
        <AlignLeft :size="13" />
      </button>
      <button
        type="button"
        class="zg-ve-icon-action"
        :class="{ 'is-active': align === 'center' }"
        title="居中对齐"
        aria-label="居中对齐"
        @click="setAlign('center')"
      >
        <AlignCenter :size="13" />
      </button>
      <button
        type="button"
        class="zg-ve-icon-action"
        :class="{ 'is-active': align === 'right' }"
        title="右对齐"
        aria-label="右对齐"
        @click="setAlign('right')"
      >
        <AlignRight :size="13" />
      </button>
      <button
        type="button"
        class="zg-ve-icon-action"
        :class="{ 'is-active': align === 'justify' }"
        title="两端对齐"
        aria-label="两端对齐"
        @click="setAlign('justify')"
      >
        <AlignJustify :size="13" />
      </button>
      <span class="zg-ve-bar-sep" />
      <button
        type="button"
        class="zg-ve-icon-action is-danger"
        title="删除对齐容器"
        aria-label="删除对齐容器"
        @click="removeBlock"
      >
        <Trash2 :size="13" />
      </button>
    </div>

    <NodeViewContent class="zg-ve-node-content" />
  </NodeViewWrapper>
</template>
