<script setup lang="ts">
import { ref, watch } from 'vue'
import ReaderSidebarNode from '@/components/reader/ReaderSidebarNode.vue'
import type { PublicDocTreeNode } from '@/types/reader'

const props = defineProps<{
  nodes: PublicDocTreeNode[]
  username: string
  bookSlug: string
  activeDocSlug: string
}>()

const emit = defineEmits<{
  navigate: []
}>()

const expandedIds = ref<Set<string>>(new Set())
let lastBookKey = ''

function findAncestorIds(
  nodes: PublicDocTreeNode[],
  targetSlug: string,
  trail: string[] = [],
): string[] | null {
  for (const node of nodes) {
    if (node.nodeType === 'DOC' && node.readable && node.slug === targetSlug) {
      return trail
    }
    if (node.children.length > 0) {
      const found = findAncestorIds(node.children, targetSlug, [...trail, node.id])
      if (found) return found
    }
  }
  return null
}

function syncExpansion(isNewBook: boolean): void {
  const next = isNewBook ? new Set<string>() : new Set(expandedIds.value)

  // 新打开一本知识库时默认展开根级分组与有子节点的顶层项，保持目录一目了然
  if (isNewBook) {
    for (const node of props.nodes) {
      if (node.nodeType === 'GROUP' && node.children.length > 0) {
        next.add(node.id)
      }
    }
  }

  // 自动展开当前激活文档的所有祖先节点
  if (props.activeDocSlug) {
    const ancestors = findAncestorIds(props.nodes, props.activeDocSlug)
    if (ancestors) {
      for (const id of ancestors) {
        next.add(id)
      }
    }
  }

  expandedIds.value = next
}

watch(
  [() => props.username, () => props.bookSlug, () => props.nodes, () => props.activeDocSlug],
  () => {
    const bookKey = `${props.username}/${props.bookSlug}`
    const isNewBook = bookKey !== lastBookKey
    lastBookKey = bookKey
    syncExpansion(isNewBook)
  },
  { immediate: true },
)

function toggleNode(nodeId: string): void {
  const next = new Set(expandedIds.value)
  if (next.has(nodeId)) {
    next.delete(nodeId)
  } else {
    next.add(nodeId)
  }
  expandedIds.value = next
}
</script>

<template>
  <nav class="rst-nav" aria-label="文档目录">
    <p v-if="nodes.length === 0" class="rst-empty">暂无已发布文档</p>
    <ul v-else class="rst-list">
      <ReaderSidebarNode
        v-for="node in nodes"
        :key="node.id"
        :node="node"
        :username="username"
        :book-slug="bookSlug"
        :active-doc-slug="activeDocSlug"
        :expanded-ids="expandedIds"
        @toggle="toggleNode"
        @navigate="emit('navigate')"
      />
    </ul>
  </nav>
</template>

<style scoped>
.rst-nav {
  width: 100%;
}

.rst-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 0;
  margin: 0;
}

.rst-empty {
  padding: 12px 8px;
  font-size: 13px;
  color: var(--zg-text-faint);
}
</style>
