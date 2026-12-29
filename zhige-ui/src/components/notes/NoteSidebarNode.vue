<script setup lang="ts">
/**
 * 左侧目录树递归节点渲染组件。
 * 负责单行节点的展开折叠、状态徽标展示、站长悬停操作按钮以及拖拽放置位置判定与视觉反馈。
 */
import { computed, inject } from 'vue'
import {
  ChevronRight,
  ExternalLink,
  FileText,
  Folder,
  FolderOpen,
  Lock,
  Pencil,
  Plus,
  RotateCcw,
  Trash2,
} from 'lucide-vue-next'
import type { DropPosition, NoteTreeNode } from '@/types/note'
import { MAX_TREE_DEPTH } from '@/utils/docTree'
import { isSafeExternalUrl } from '@/utils/format'
import { NOTE_TREE_CTX_KEY } from './noteTreeContext'

defineOptions({ name: 'NoteSidebarNode' })

const props = defineProps<{
  node: NoteTreeNode
}>()

const ctx = inject(NOTE_TREE_CTX_KEY)
if (!ctx) {
  throw new Error('NoteSidebarNode 必须在 NoteSidebarTree 内使用')
}

const hasChildren = computed(() => (props.node.children?.length ?? 0) > 0)
const isGroup = computed(() => props.node.nodeType === 'GROUP')
const isLink = computed(() => props.node.nodeType === 'LINK')
const isDoc = computed(() => props.node.nodeType === 'DOC')
const isExpanded = computed(() => ctx.expandedIds.value.has(props.node.id))
const isActive = computed(() => isDoc.value && ctx.activeSlug.value === props.node.slug)
const canAddChild = computed(() => !isLink.value && props.node.depth < MAX_TREE_DEPTH)
const safeHref = computed(() =>
  isLink.value && isSafeExternalUrl(props.node.externalUrl) ? props.node.externalUrl! : '',
)

const showChevron = computed(() => hasChildren.value || (ctx.ownerMode.value && isGroup.value))
const visualLevel = computed(() => Math.max(0, props.node.depth - 1 - ctx.depthOffset.value))
const indentPx = computed(() => 6 + visualLevel.value * 14)

const isDragged = computed(() => ctx.draggedId.value === props.node.id)
const activeDrop = computed(() => {
  const ind = ctx.dropIndicator.value
  return ind && ind.targetId === props.node.id ? ind : null
})

/**
 * 根据鼠标在目标行内的垂直比例判定拖放落点位置（前 / 内 / 后）。
 *
 * @param event 原生拖拽事件对象
 * @returns 计算得出的放置位置类型
 */
function resolveDropPosition(event: DragEvent): DropPosition {
  const el = event.currentTarget as HTMLElement | null
  if (!el) return 'inside'
  const rect = el.getBoundingClientRect()
  const ratio = (event.clientY - rect.top) / Math.max(1, rect.height)
  if (ratio < 0.28) return 'before'
  if (ratio > 0.72) return 'after'
  return 'inside'
}

/**
 * 在站长模式下启动节点拖拽并通知目录树上下文。
 *
 * @param event 原生 dragstart 事件
 */
function handleDragStart(event: DragEvent): void {
  if (!ctx?.ownerMode.value || ctx.busyMove.value) {
    event.preventDefault()
    return
  }
  event.stopPropagation()
  if (event.dataTransfer) {
    event.dataTransfer.effectAllowed = 'move'
    event.dataTransfer.setData('text/plain', props.node.id)
  }
  ctx.startDrag(props.node.id)
}

/**
 * 处理拖拽经过当前节点行时的落点校验与鼠标放置效果提示。
 *
 * @param event 原生 dragover 事件
 */
function handleDragOver(event: DragEvent): void {
  if (!ctx?.ownerMode.value || !ctx.draggedId.value) return
  event.preventDefault()
  event.stopPropagation()
  const position = resolveDropPosition(event)
  ctx.updateDragOver(props.node.id, position)
  if (event.dataTransfer) {
    event.dataTransfer.dropEffect = ctx.dropIndicator.value?.allowed ? 'move' : 'none'
  }
}

/**
 * 在当前节点行释放拖拽并提交移动请求。
 *
 * @param event 原生 drop 事件
 */
function handleDrop(event: DragEvent): void {
  if (!ctx?.ownerMode.value || !ctx.draggedId.value) return
  event.preventDefault()
  event.stopPropagation()
  const position = resolveDropPosition(event)
  ctx.commitDrop(props.node.id, position)
}

/** 拖拽结束时清理全局拖拽高亮状态。 */
function handleDragEnd(): void {
  ctx?.clearDrag()
}

/** 处理节点行点击：分组切换展开、外链新标签安全打开、文档通知父组件跳转。 */
function handleRowClick(): void {
  if (!ctx) return
  if (isGroup.value) {
    ctx.toggleExpand(props.node.id)
    return
  }
  if (isLink.value) {
    if (safeHref.value) {
      window.open(safeHref.value, '_blank', 'noopener,noreferrer')
    }
    return
  }
  ctx.onSelectNode(props.node)
}
</script>

<template>
  <li class="nsn-item">
    <div
      class="nsn-row group"
      :class="{
        'is-active': isActive,
        'is-group': isGroup,
        'is-dragging': isDragged,
        'is-drop-before': activeDrop && activeDrop.position === 'before' && activeDrop.allowed,
        'is-drop-after': activeDrop && activeDrop.position === 'after' && activeDrop.allowed,
        'is-drop-inside': activeDrop && activeDrop.position === 'inside' && activeDrop.allowed,
        'is-drop-invalid': activeDrop && !activeDrop.allowed,
      }"
      :style="{ paddingLeft: `${indentPx}px` }"
      :draggable="ctx.ownerMode.value && !ctx.busyMove.value"
      @dragstart="handleDragStart"
      @dragover="handleDragOver"
      @drop="handleDrop"
      @dragend="handleDragEnd"
      @click="handleRowClick"
    >
      <!-- 展开折叠箭头 -->
      <button
        v-if="showChevron"
        type="button"
        class="nsn-chevron-btn"
        :aria-label="isExpanded ? '收起' : '展开'"
        @click.stop="ctx.toggleExpand(node.id)"
      >
        <ChevronRight
          :size="13"
          class="nsn-chevron"
          :class="{ 'is-expanded': isExpanded }"
        />
      </button>
      <span v-else class="nsn-chevron-spacer" />

      <!-- 节点图标 -->
      <span class="nsn-icon" :class="{ 'is-active': isActive }">
        <FolderOpen v-if="isGroup && isExpanded" :size="14" :stroke-width="1.8" />
        <Folder v-else-if="isGroup" :size="14" :stroke-width="1.8" />
        <ExternalLink v-else-if="isLink" :size="13" :stroke-width="1.85" />
        <FileText v-else :size="13.5" :stroke-width="1.8" />
      </span>

      <!-- 标题 -->
      <span class="nsn-title" :title="node.title">
        {{ node.title }}
      </span>

      <!-- 站长态状态徽标 -->
      <span v-if="ctx.ownerMode.value" class="nsn-badges">
        <Lock
          v-if="node.visibility === 'PRIVATE'"
          :size="11"
          class="nsn-private-icon"
          title="私密（仅站长可见）"
        />
        <span
          v-if="isDoc && !node.isPublished"
          class="nsn-draft-pill"
          title="未发布草稿"
        >
          草稿
        </span>
        <span
          v-else-if="isDoc && node.hasUnpublishedChanges"
          class="nsn-dirty-dot"
          title="有未发布的修改"
        />
      </span>

      <!-- 站长态 hover 操作栏 -->
      <span v-if="ctx.ownerMode.value" class="nsn-actions" @click.stop>
        <button
          v-if="isDoc && node.isPublished && node.hasUnpublishedChanges"
          type="button"
          class="nsn-act-btn is-warn"
          title="放弃未发布草稿，还原为已发布版"
          aria-label="还原未发布草稿"
          @click="ctx.confirmDiscardDraft(node)"
        >
          <RotateCcw :size="11.5" />
        </button>
        <button
          v-if="canAddChild"
          type="button"
          class="nsn-act-btn"
          title="新建子项"
          aria-label="新建子项"
          @click="ctx.openCreateChild(node)"
        >
          <Plus :size="12.5" />
        </button>
        <button
          type="button"
          class="nsn-act-btn"
          title="编辑属性 / 重命名"
          aria-label="编辑属性"
          @click="ctx.openEditNode(node)"
        >
          <Pencil :size="11.5" />
        </button>
        <button
          type="button"
          class="nsn-act-btn is-danger"
          title="移入回收站"
          aria-label="移入回收站"
          @click="ctx.confirmDeleteNode(node)"
        >
          <Trash2 :size="11.5" />
        </button>
      </span>

      <!-- 非法拖放提示气泡 -->
      <span
        v-if="activeDrop && !activeDrop.allowed && activeDrop.reason"
        class="nsn-drop-reason"
      >
        {{ activeDrop.reason }}
      </span>
    </div>

    <!-- 递归子节点 -->
    <ul v-if="hasChildren && isExpanded" class="nsn-children">
      <NoteSidebarNode
        v-for="child in node.children"
        :key="child.id"
        :node="child"
      />
    </ul>
  </li>
</template>

<style scoped>
.nsn-item {
  list-style: none;
  margin: 0;
  padding: 0;
}

.nsn-row {
  position: relative;
  display: flex;
  align-items: center;
  gap: 5px;
  min-height: 32px;
  padding: 4px 7px;
  border: 1px solid transparent;
  border-radius: 8px;
  color: var(--zg-text-secondary);
  font-size: 13px;
  line-height: 1.4;
  cursor: pointer;
  user-select: none;
  transition:
    background-color 130ms var(--zg-ease),
    border-color 130ms var(--zg-ease),
    color 130ms var(--zg-ease),
    box-shadow 130ms var(--zg-ease);
}

.nsn-row:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.nsn-row.is-group {
  color: var(--zg-text-primary);
  font-weight: 580;
}

.nsn-row.is-active {
  background-color: var(--zg-accent-soft);
  border-color: var(--zg-accent-border);
  color: var(--zg-accent-text);
  font-weight: 600;
  box-shadow: var(--zg-specular-top);
}

.nsn-row.is-dragging {
  opacity: 0.42;
}

/* 拖放指示线 */
.nsn-row.is-drop-before::before,
.nsn-row.is-drop-after::after {
  content: "";
  position: absolute;
  left: 6px;
  right: 6px;
  height: 2px;
  border-radius: 999px;
  background-color: var(--zg-accent);
  pointer-events: none;
  z-index: 4;
}

.nsn-row.is-drop-before::before {
  top: -1px;
}

.nsn-row.is-drop-after::after {
  bottom: -1px;
}

.nsn-row.is-drop-inside {
  background-color: var(--zg-accent-soft-hover);
  box-shadow: inset 0 0 0 1.5px var(--zg-accent);
}

.nsn-row.is-drop-invalid {
  box-shadow: inset 0 0 0 1.5px var(--zg-status-err);
  background-color: var(--zg-status-err-bg);
}

.nsn-drop-reason {
  position: absolute;
  right: 6px;
  top: -22px;
  z-index: 20;
  padding: 2px 7px;
  border-radius: 5px;
  background-color: var(--zg-status-err);
  color: #fff;
  font-size: 10.5px;
  font-weight: 550;
  white-space: nowrap;
  pointer-events: none;
  box-shadow: var(--zg-shadow-soft);
}

.nsn-chevron-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 17px;
  height: 17px;
  border: 0;
  border-radius: 4px;
  background: transparent;
  color: var(--zg-text-faint);
  cursor: pointer;
  flex-shrink: 0;
  padding: 0;
}

.nsn-chevron-btn:hover {
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-primary);
}

.nsn-chevron-spacer {
  width: 17px;
  height: 17px;
  flex-shrink: 0;
}

.nsn-chevron {
  transition: transform 150ms var(--zg-ease);
}

.nsn-chevron.is-expanded {
  transform: rotate(90deg);
}

.nsn-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  color: var(--zg-text-faint);
  flex-shrink: 0;
}

.nsn-row:hover .nsn-icon,
.nsn-row.is-group .nsn-icon {
  color: var(--zg-text-muted);
}

.nsn-icon.is-active {
  color: var(--zg-accent-text);
}

.nsn-title {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.nsn-badges {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
}

.nsn-row:hover .nsn-badges {
  display: none;
}

.nsn-private-icon {
  color: var(--zg-callout-warning-title);
  opacity: 0.9;
}

.nsn-draft-pill {
  padding: 0 5px;
  border-radius: 4px;
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-faint);
  font-size: 10px;
  font-weight: 550;
  line-height: 1.5;
}

.nsn-dirty-dot {
  width: 6px;
  height: 6px;
  border-radius: 999px;
  background-color: var(--zg-status-warn);
}

.nsn-actions {
  display: none;
  align-items: center;
  gap: 1px;
  flex-shrink: 0;
}

.nsn-row:hover .nsn-actions {
  display: inline-flex;
}

.nsn-act-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 21px;
  height: 21px;
  border: 0;
  border-radius: 5px;
  background: transparent;
  color: var(--zg-text-muted);
  cursor: pointer;
  padding: 0;
  transition: background-color 110ms var(--zg-ease), color 110ms var(--zg-ease);
}

.nsn-act-btn:hover {
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-primary);
}

.nsn-act-btn.is-warn:hover {
  background-color: var(--zg-status-warn-bg);
  color: var(--zg-status-warn);
}

.nsn-act-btn.is-danger:hover {
  background-color: var(--zg-status-err-bg);
  color: var(--zg-status-err);
}

.nsn-children {
  position: relative;
  margin: 1px 0 2px;
  padding: 0;
}
</style>
