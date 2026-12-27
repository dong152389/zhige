<script setup lang="ts">
import { computed, provide, ref, watch } from 'vue'
import { NButton } from 'naive-ui'
import { FilePlus2, FolderPlus, FolderTree, Link2 } from 'lucide-vue-next'
import type { DocNodeType, DocTreeNode, DropPosition } from '@/types/doc'
import DocTreeRow from '@/components/tree/DocTreeRow.vue'
import {
  DOC_TREE_CONTEXT_KEY,
  type ActiveDropState,
  type DocTreeMoveEvent,
} from '@/components/tree/treeContext'
import {
  collectAncestorIds,
  collectExpandableIds,
  validateDropToRootEnd,
  validateTreeDrop,
} from '@/utils/docTree'
import { toastWarning } from '@/utils/feedback'

const props = withDefaults(
  defineProps<{
    bookId: string
    nodes: DocTreeNode[]
    moving?: boolean
  }>(),
  {
    moving: false,
  },
)

const emit = defineEmits<{
  (e: 'add-child', payload: { parent: DocTreeNode | null; nodeType: DocNodeType }): void
  (e: 'edit-node', node: DocTreeNode): void
  (e: 'delete-node', node: DocTreeNode): void
  (e: 'move-node', payload: DocTreeMoveEvent): void
}>()

const expandedIds = ref<Set<string>>(new Set())
const hasInitializedExpand = ref(false)
const draggingId = ref<string | null>(null)
const dropState = ref<ActiveDropState | null>(null)
const rootDropActive = ref(false)

// 首次加载有数据时默认展开前两层，避免深层目录一上来拥挤
watch(
  () => props.nodes,
  (nextNodes) => {
    if (!hasInitializedExpand.value && nextNodes.length > 0) {
      const initial = new Set<string>()
      const visit = (list: DocTreeNode[]) => {
        for (const node of list) {
          if (node.depth <= 2 && (node.children?.length || node.nodeType === 'GROUP')) {
            initial.add(node.id)
          }
          if (node.children?.length) {
            visit(node.children)
          }
        }
      }
      visit(nextNodes)
      expandedIds.value = initial
      hasInitializedExpand.value = true
    }
  },
  { immediate: true },
)

// 切换知识库时重置展开状态
watch(
  () => props.bookId,
  () => {
    hasInitializedExpand.value = false
    expandedIds.value = new Set()
    clearDragState()
  },
)

function clearDragState(): void {
  draggingId.value = null
  dropState.value = null
  rootDropActive.value = false
}

function toggleExpand(nodeId: string): void {
  const next = new Set(expandedIds.value)
  if (next.has(nodeId)) {
    next.delete(nodeId)
  } else {
    next.add(nodeId)
  }
  expandedIds.value = next
}

function expandAll(): void {
  expandedIds.value = new Set(collectExpandableIds(props.nodes))
}

function collapseAll(): void {
  expandedIds.value = new Set()
}

function revealNode(nodeId: string): void {
  const ancestors = collectAncestorIds(props.nodes, nodeId)
  if (!ancestors?.length) return
  const next = new Set(expandedIds.value)
  for (const id of ancestors) {
    next.add(id)
  }
  expandedIds.value = next
}

function expandNode(nodeId: string): void {
  const next = new Set(expandedIds.value)
  next.add(nodeId)
  expandedIds.value = next
}

function onDragStart(nodeId: string, event: DragEvent): void {
  draggingId.value = nodeId
  dropState.value = null
  rootDropActive.value = false
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = 'move'
    event.dataTransfer.setData('text/plain', nodeId)
  }
}

function onDragEnd(): void {
  clearDragState()
}

function onRowDragOver(node: DocTreeNode, position: DropPosition, event: DragEvent): void {
  const currentDragging = draggingId.value
  if (!currentDragging) return

  rootDropActive.value = false
  if (currentDragging === node.id) {
    dropState.value = null
    if (event.dataTransfer) {
      event.dataTransfer.dropEffect = 'none'
    }
    return
  }

  const validation = validateTreeDrop(props.nodes, currentDragging, node.id, position)
  dropState.value = {
    targetId: node.id,
    position,
    allowed: validation.allowed,
    reason: validation.reason,
  }
  if (event.dataTransfer) {
    event.dataTransfer.dropEffect = validation.allowed ? 'move' : 'none'
  }
}

function onRowDragLeave(nodeId: string): void {
  if (dropState.value?.targetId === nodeId) {
    dropState.value = null
  }
}

function onRowDrop(node: DocTreeNode, position: DropPosition, event: DragEvent): void {
  const currentDragging = draggingId.value || event.dataTransfer?.getData('text/plain') || null
  clearDragState()
  if (!currentDragging) return

  const validation = validateTreeDrop(props.nodes, currentDragging, node.id, position)
  if (!validation.allowed) {
    if (!validation.isNoOp && validation.reason) {
      toastWarning(validation.reason)
    }
    return
  }
  if (validation.isNoOp) {
    return
  }
  if (validation.targetParentId === undefined || validation.targetIndex === undefined) {
    return
  }

  if (position === 'inside') {
    expandNode(node.id)
  }

  emit('move-node', {
    nodeId: currentDragging,
    targetParentId: validation.targetParentId,
    targetIndex: validation.targetIndex,
  })
}

function handleRootDragOver(event: DragEvent): void {
  if (!draggingId.value) return
  event.preventDefault()
  dropState.value = null
  rootDropActive.value = true
  if (event.dataTransfer) {
    event.dataTransfer.dropEffect = 'move'
  }
}

function handleRootDragLeave(): void {
  rootDropActive.value = false
}

function handleRootDrop(event: DragEvent): void {
  const currentDragging = draggingId.value || event.dataTransfer?.getData('text/plain') || null
  clearDragState()
  if (!currentDragging) return

  const validation = validateDropToRootEnd(props.nodes, currentDragging)
  if (!validation.allowed || validation.isNoOp) return
  if (validation.targetParentId === undefined || validation.targetIndex === undefined) return

  emit('move-node', {
    nodeId: currentDragging,
    targetParentId: validation.targetParentId,
    targetIndex: validation.targetIndex,
  })
}

provide(DOC_TREE_CONTEXT_KEY, {
  bookId: computed(() => props.bookId),
  expandedIds,
  draggingId,
  dropState,
  moving: computed(() => props.moving),
  toggleExpand,
  onDragStart,
  onDragEnd,
  onRowDragOver,
  onRowDragLeave,
  onRowDrop,
  onRequestAddChild: (parent, nodeType) => emit('add-child', { parent, nodeType }),
  onRequestEdit: (node) => emit('edit-node', node),
  onRequestDelete: (node) => emit('delete-node', node),
})

defineExpose({
  expandAll,
  collapseAll,
  expandNode,
  revealNode,
})
</script>

<template>
  <div class="relative" :class="moving ? 'opacity-70 pointer-events-none transition-opacity' : ''">
    <!-- 空目录状态 -->
    <div
      v-if="nodes.length === 0"
      class="flex flex-col items-center justify-center rounded-control border border-dashed border-line-strong bg-subtle px-6 py-14 text-center"
    >
      <span class="inline-flex h-11 w-11 items-center justify-center rounded-card bg-accent-soft text-accent-text">
        <FolderTree :size="20" :stroke-width="1.8" />
      </span>
      <h3 class="mt-3.5 text-[14.5px] font-semibold text-ink-primary">目录还是空的</h3>
      <p class="mt-1 max-w-[360px] text-[13px] text-ink-muted">
        从创建第一篇文档、分组或外链开始搭建你的知识库结构，最多支持 4 级嵌套与拖拽排序。
      </p>
      <div class="mt-5 flex flex-wrap items-center justify-center gap-2">
        <NButton
          type="primary"
          size="small"
          @click="emit('add-child', { parent: null, nodeType: 'DOC' })"
        >
          <template #icon><FilePlus2 :size="14" /></template>
          新建文档
        </NButton>
        <NButton
          secondary
          size="small"
          @click="emit('add-child', { parent: null, nodeType: 'GROUP' })"
        >
          <template #icon><FolderPlus :size="14" /></template>
          新建分组
        </NButton>
        <NButton
          secondary
          size="small"
          @click="emit('add-child', { parent: null, nodeType: 'LINK' })"
        >
          <template #icon><Link2 :size="14" /></template>
          新建外链
        </NButton>
      </div>
    </div>

    <!-- 目录树列表 -->
    <template v-else>
      <ul class="space-y-0.5" role="tree" aria-label="知识库目录树">
        <DocTreeRow
          v-for="node in nodes"
          :key="node.id"
          :node="node"
        />
      </ul>

      <!-- 拖拽时的根目录释放区 -->
      <div
        v-if="draggingId"
        class="mt-2 flex h-10 items-center justify-center rounded-control border border-dashed text-[12.5px] font-medium transition-colors"
        :class="
          rootDropActive
            ? 'border-[var(--zg-accent)] bg-accent-soft text-accent-text'
            : 'border-line-strong bg-subtle text-ink-muted'
        "
        @dragover="handleRootDragOver"
        @dragleave="handleRootDragLeave"
        @drop="handleRootDrop"
      >
        拖拽到此处移至根目录末尾
      </div>
    </template>
  </div>
</template>
