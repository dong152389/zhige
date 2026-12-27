<script setup lang="ts">
import { computed, h, inject, ref } from 'vue'
import { NDropdown, NTooltip, type DropdownOption } from 'naive-ui'
import {
  ChevronRight,
  ExternalLink,
  FilePenLine,
  FilePlus2,
  FileText,
  Folder,
  FolderOpen,
  FolderPlus,
  GripVertical,
  Link2,
  Pencil,
  Plus,
  Trash2,
} from 'lucide-vue-next'
import type { DocNodeType, DocTreeNode, DropPosition } from '@/types/doc'
import { DOC_TREE_CONTEXT_KEY } from '@/components/tree/treeContext'
import { MAX_TREE_DEPTH } from '@/utils/docTree'
import { getUrlHostname, isSafeHttpUrl } from '@/utils/kb'

defineOptions({
  name: 'DocTreeRow',
})

const props = defineProps<{
  node: DocTreeNode
}>()

const ctx = inject(DOC_TREE_CONTEXT_KEY)
if (!ctx) {
  throw new Error('DocTreeRow 必须在 DocTree 组件内部使用')
}

const dropdownOpen = ref(false)

const hasChildren = computed(() => (props.node.children?.length ?? 0) > 0)
const isCollapsible = computed(() => hasChildren.value || props.node.nodeType === 'GROUP')
const isExpanded = computed(() => ctx.expandedIds.value.has(props.node.id))
const isDraggingSelf = computed(() => ctx.draggingId.value === props.node.id)
const isAnyDragging = computed(() => ctx.draggingId.value !== null)
const canAddChild = computed(
  () => props.node.nodeType !== 'LINK' && props.node.depth < MAX_TREE_DEPTH,
)
const indentPx = computed(() => (Math.max(1, props.node.depth) - 1) * 20 + 6)
const guideLeftPx = computed(() => indentPx.value + 21)

const editorPath = computed(
  () => `/workspace/books/${ctx.bookId.value}/docs/${props.node.id}/edit`,
)

const safeExternalUrl = computed(() =>
  props.node.nodeType === 'LINK' && isSafeHttpUrl(props.node.externalUrl)
    ? (props.node.externalUrl as string).trim()
    : '',
)

const externalHostname = computed(() => getUrlHostname(safeExternalUrl.value))

const docStatusMeta = computed(() => {
  if (!props.node.isPublished) {
    return { label: '草稿', dotClass: 'bg-[var(--zg-text-faint)]', textClass: 'text-ink-faint' }
  }
  if (props.node.hasUnpublishedChanges) {
    return {
      label: '有改动',
      dotClass: 'bg-[var(--zg-status-warn)]',
      textClass: 'text-[var(--zg-status-warn)]',
    }
  }
  return {
    label: '已发布',
    dotClass: 'bg-[var(--zg-accent)]',
    textClass: 'text-accent-text',
  }
})

const currentDrop = computed(() => {
  const state = ctx.dropState.value
  if (!state || state.targetId !== props.node.id) return null
  return state
})

const addChildOptions: DropdownOption[] = [
  {
    label: '新建子文档',
    key: 'DOC',
    icon: () => h(FilePlus2, { size: 14, strokeWidth: 1.85 }),
  },
  {
    label: '新建子分组',
    key: 'GROUP',
    icon: () => h(FolderPlus, { size: 14, strokeWidth: 1.85 }),
  },
  {
    label: '新建外链',
    key: 'LINK',
    icon: () => h(Link2, { size: 14, strokeWidth: 1.85 }),
  },
]

function handleAddChildSelect(key: string | number): void {
  dropdownOpen.value = false
  if (key === 'DOC' || key === 'GROUP' || key === 'LINK') {
    ctx?.onRequestAddChild(props.node, key as DocNodeType)
  }
}

function resolveDropPosition(event: DragEvent): DropPosition {
  const el = event.currentTarget as HTMLElement | null
  if (!el) return 'inside'
  const rect = el.getBoundingClientRect()
  const ratio = rect.height > 0 ? (event.clientY - rect.top) / rect.height : 0.5
  if (ratio < 0.25) return 'before'
  if (ratio > 0.75) return 'after'
  return 'inside'
}

function handleDragStart(event: DragEvent): void {
  if (ctx?.moving.value) {
    event.preventDefault()
    return
  }
  ctx?.onDragStart(props.node.id, event)
}

function handleDragOver(event: DragEvent): void {
  if (!ctx?.draggingId.value) return
  event.preventDefault()
  event.stopPropagation()
  const position = resolveDropPosition(event)
  ctx.onRowDragOver(props.node, position, event)
}

function handleDragLeave(event: DragEvent): void {
  const current = event.currentTarget as HTMLElement | null
  const related = event.relatedTarget as Node | null
  if (current && related && current.contains(related)) return
  ctx?.onRowDragLeave(props.node.id)
}

function handleDrop(event: DragEvent): void {
  if (!ctx?.draggingId.value) return
  event.preventDefault()
  event.stopPropagation()
  const position = resolveDropPosition(event)
  ctx.onRowDrop(props.node, position, event)
}

function handlePrimaryClick(): void {
  if (isCollapsible.value && props.node.nodeType === 'GROUP') {
    ctx?.toggleExpand(props.node.id)
  }
}
</script>

<template>
  <li class="relative select-none" role="treeitem" :aria-expanded="isCollapsible ? isExpanded : undefined">
    <!-- 单行主体（独立于子容器，确保拖拽命中区仅测量当前行高度） -->
    <div
      :draggable="!ctx.moving.value"
      class="group relative flex h-[38px] items-center gap-1.5 rounded-[7px] pr-2 text-[13.5px] transition-colors"
      :class="[
        isDraggingSelf ? 'opacity-35' : 'opacity-100',
        currentDrop?.position === 'inside'
          ? currentDrop.allowed
            ? 'bg-accent-soft ring-1 ring-inset ring-[var(--zg-accent)]'
            : 'bg-[var(--zg-status-err-bg)] ring-1 ring-inset ring-[var(--zg-status-err)]'
          : currentDrop && !currentDrop.allowed
            ? 'bg-[var(--zg-status-err-bg)]'
            : isAnyDragging
              ? 'hover:bg-transparent'
              : 'hover:bg-[var(--zg-bg-hover)]',
      ]"
      :style="{ paddingLeft: `${indentPx}px` }"
      @dragstart="handleDragStart"
      @dragend="ctx.onDragEnd()"
      @dragover="handleDragOver"
      @dragleave="handleDragLeave"
      @drop="handleDrop"
    >
      <!-- 顶部插入指示线（before） -->
      <div
        v-if="currentDrop?.position === 'before'"
        class="pointer-events-none absolute -top-[1px] right-2 z-20 h-[2px] rounded-full"
        :class="currentDrop.allowed ? 'bg-[var(--zg-accent)]' : 'bg-[var(--zg-status-err)]'"
        :style="{ left: `${indentPx}px` }"
      >
        <span
          class="absolute -left-[3px] -top-[2.5px] h-[7px] w-[7px] rounded-full"
          :class="currentDrop.allowed ? 'bg-[var(--zg-accent)]' : 'bg-[var(--zg-status-err)]'"
        />
      </div>

      <!-- 底部插入指示线（after） -->
      <div
        v-if="currentDrop?.position === 'after'"
        class="pointer-events-none absolute -bottom-[1px] right-2 z-20 h-[2px] rounded-full"
        :class="currentDrop.allowed ? 'bg-[var(--zg-accent)]' : 'bg-[var(--zg-status-err)]'"
        :style="{ left: `${indentPx}px` }"
      >
        <span
          class="absolute -left-[3px] -top-[2.5px] h-[7px] w-[7px] rounded-full"
          :class="currentDrop.allowed ? 'bg-[var(--zg-accent)]' : 'bg-[var(--zg-status-err)]'"
        />
      </div>

      <!-- 拖拽手柄 -->
      <span
        class="inline-flex h-5 w-4 shrink-0 items-center justify-center rounded text-ink-faint opacity-45 transition-opacity group-hover:opacity-100 cursor-grab active:cursor-grabbing"
        title="拖拽调整顺序或层级"
      >
        <GripVertical :size="13" />
      </span>

      <!-- 展开 / 收起箭头 -->
      <button
        v-if="isCollapsible"
        type="button"
        draggable="false"
        class="inline-flex h-[18px] w-[18px] shrink-0 items-center justify-center rounded text-ink-muted transition-colors hover:bg-[var(--zg-bg-muted)] hover:text-ink-primary cursor-pointer"
        :aria-label="isExpanded ? '收起子节点' : '展开子节点'"
        @click.stop="ctx.toggleExpand(node.id)"
      >
        <ChevronRight
          :size="13.5"
          class="transition-transform duration-150"
          :class="isExpanded ? 'rotate-90' : 'rotate-0'"
        />
      </button>
      <span v-else class="inline-block w-[18px] shrink-0" />

      <!-- 节点类型图标 -->
      <span class="inline-flex h-4 w-4 shrink-0 items-center justify-center">
        <FolderOpen
          v-if="node.nodeType === 'GROUP' && isExpanded"
          :size="14.5"
          class="text-accent-text"
          :stroke-width="1.8"
        />
        <Folder
          v-else-if="node.nodeType === 'GROUP'"
          :size="14.5"
          class="text-accent-text"
          :stroke-width="1.8"
        />
        <ExternalLink
          v-else-if="node.nodeType === 'LINK'"
          :size="13.5"
          class="text-ink-muted"
          :stroke-width="1.8"
        />
        <FileText
          v-else
          :size="14"
          class="text-ink-secondary"
          :stroke-width="1.8"
        />
      </span>

      <!-- 标题区 -->
      <div class="flex min-w-0 flex-1 items-center gap-2">
        <RouterLink
          v-if="node.nodeType === 'DOC'"
          :to="editorPath"
          draggable="false"
          class="truncate font-medium text-ink-primary transition-colors hover:text-accent-text"
        >
          {{ node.title }}
        </RouterLink>
        <a
          v-else-if="node.nodeType === 'LINK' && safeExternalUrl"
          :href="safeExternalUrl"
          target="_blank"
          rel="noopener noreferrer"
          draggable="false"
          class="truncate font-medium text-ink-primary transition-colors hover:text-accent-text"
        >
          {{ node.title }}
        </a>
        <button
          v-else
          type="button"
          draggable="false"
          class="truncate bg-transparent p-0 text-left font-semibold text-ink-primary cursor-pointer"
          @click="handlePrimaryClick"
        >
          {{ node.title }}
        </button>

        <!-- 文档发布状态指示（拖拽 hover 提示激活时隐藏以避免拥挤） -->
        <span
          v-if="node.nodeType === 'DOC' && !currentDrop"
          class="inline-flex shrink-0 items-center gap-1 rounded-full bg-subtle px-1.5 py-0.5 text-[11px] font-medium"
          :class="docStatusMeta.textClass"
          :title="docStatusMeta.label"
        >
          <span class="h-[5.5px] w-[5.5px] rounded-full" :class="docStatusMeta.dotClass" />
          <span class="hidden sm:inline leading-none">{{ docStatusMeta.label }}</span>
        </span>

        <!-- 分组子项计数 -->
        <span
          v-else-if="node.nodeType === 'GROUP' && hasChildren && !currentDrop"
          class="hidden shrink-0 rounded bg-muted px-1.5 py-0.5 font-mono text-[10.5px] leading-none text-ink-faint sm:inline"
        >
          {{ node.children.length }}
        </span>

        <!-- 外链域名提示 -->
        <span
          v-else-if="node.nodeType === 'LINK' && externalHostname && !currentDrop"
          class="hidden max-w-[140px] truncate font-mono text-[11px] text-ink-faint md:inline"
        >
          {{ externalHostname }}
        </span>
      </div>

      <!-- 拖拽反馈标签 -->
      <span
        v-if="currentDrop"
        class="pointer-events-none shrink-0 rounded-full px-2 py-0.5 text-[11px] font-medium leading-none"
        :class="
          currentDrop.allowed
            ? 'bg-accent-soft text-accent-text border border-accent-border'
            : 'bg-[var(--zg-status-err-bg)] text-[var(--zg-status-err)] border border-[var(--zg-status-err)]'
        "
      >
        {{
          currentDrop.allowed
            ? currentDrop.position === 'inside'
              ? '移入子级'
              : currentDrop.position === 'before'
                ? '插入上方'
                : '插入下方'
            : currentDrop.reason || '不可放置'
        }}
      </span>

      <!-- 行内悬浮操作栏 -->
      <div
        v-else-if="!isAnyDragging"
        class="flex shrink-0 items-center gap-0.5 transition-opacity"
        :class="
          dropdownOpen
            ? 'opacity-100'
            : 'opacity-100 sm:opacity-0 sm:group-hover:opacity-100 sm:group-focus-within:opacity-100'
        "
      >
        <NTooltip v-if="node.nodeType === 'DOC'" trigger="hover" :delay="350">
          <template #trigger>
            <RouterLink
              :to="editorPath"
              draggable="false"
              class="inline-flex h-6 w-6 items-center justify-center rounded text-ink-muted transition-colors hover:bg-accent-soft hover:text-accent-text"
              aria-label="编辑文档"
            >
              <FilePenLine :size="13.5" />
            </RouterLink>
          </template>
          编辑文档
        </NTooltip>

        <NTooltip v-else-if="node.nodeType === 'LINK' && safeExternalUrl" trigger="hover" :delay="350">
          <template #trigger>
            <a
              :href="safeExternalUrl"
              target="_blank"
              rel="noopener noreferrer"
              draggable="false"
              class="inline-flex h-6 w-6 items-center justify-center rounded text-ink-muted transition-colors hover:bg-[var(--zg-bg-muted)] hover:text-ink-primary"
              aria-label="打开外链"
            >
              <ExternalLink :size="13.5" />
            </a>
          </template>
          访问外链
        </NTooltip>

        <NDropdown
          v-if="canAddChild"
          v-model:show="dropdownOpen"
          trigger="click"
          placement="bottom-end"
          :options="addChildOptions"
          @select="handleAddChildSelect"
        >
          <button
            type="button"
            draggable="false"
            class="inline-flex h-6 w-6 items-center justify-center rounded text-ink-muted transition-colors hover:bg-accent-soft hover:text-accent-text cursor-pointer"
            title="新建子项"
            aria-label="新建子项"
            @click.stop
          >
            <Plus :size="14" />
          </button>
        </NDropdown>

        <NTooltip trigger="hover" :delay="350">
          <template #trigger>
            <button
              type="button"
              draggable="false"
              class="inline-flex h-6 w-6 items-center justify-center rounded text-ink-muted transition-colors hover:bg-[var(--zg-bg-muted)] hover:text-ink-primary cursor-pointer"
              aria-label="编辑节点"
              @click.stop="ctx.onRequestEdit(node)"
            >
              <Pencil :size="13" />
            </button>
          </template>
          编辑信息
        </NTooltip>

        <NTooltip trigger="hover" :delay="350">
          <template #trigger>
            <button
              type="button"
              draggable="false"
              class="inline-flex h-6 w-6 items-center justify-center rounded text-ink-muted transition-colors hover:bg-[var(--zg-status-err-bg)] hover:text-[var(--zg-status-err)] cursor-pointer"
              aria-label="删除节点"
              @click.stop="ctx.onRequestDelete(node)"
            >
              <Trash2 :size="13" />
            </button>
          </template>
          移入回收站
        </NTooltip>
      </div>
    </div>

    <!-- 递归子节点容器 + 左侧层级引导线 -->
    <div v-if="hasChildren && isExpanded" class="relative mt-0.5">
      <span
        class="pointer-events-none absolute bottom-1 top-0 w-px bg-line-subtle"
        :style="{ left: `${guideLeftPx}px` }"
        aria-hidden="true"
      />
      <ul class="space-y-0.5" role="group">
        <DocTreeRow
          v-for="child in node.children"
          :key="child.id"
          :node="child"
        />
      </ul>
    </div>
  </li>
</template>

<style scoped>
/* 仅用于保持模板图标按需清晰；保留占位以备后期扩展 */
</style>
