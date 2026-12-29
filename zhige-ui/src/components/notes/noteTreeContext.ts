import type { InjectionKey, Ref } from 'vue'
import type { DropPosition, NoteTreeNode } from '@/types/note'

/** 目录树拖拽放置指示线与合法性提示状态 */
export interface DropIndicatorState {
  targetId: string
  position: DropPosition
  allowed: boolean
  reason?: string
}

/** 左侧目录树组件向上下级节点共享的上下文接口 */
export interface NoteTreeContext {
  ownerMode: Ref<boolean>
  activeSlug: Ref<string>
  depthOffset: Ref<number>
  expandedIds: Ref<Set<string>>
  draggedId: Ref<string | null>
  dropIndicator: Ref<DropIndicatorState | null>
  busyMove: Ref<boolean>
  toggleExpand: (nodeId: string) => void
  onSelectNode: (node: NoteTreeNode) => void
  openCreateChild: (parent: NoteTreeNode) => void
  openEditNode: (node: NoteTreeNode) => void
  confirmDiscardDraft: (node: NoteTreeNode) => void
  confirmDeleteNode: (node: NoteTreeNode) => void
  startDrag: (nodeId: string) => void
  updateDragOver: (targetId: string, position: DropPosition) => void
  clearDrag: () => void
  commitDrop: (targetId: string, position: DropPosition) => void
}

/** 左侧目录树依赖注入键 */
export const NOTE_TREE_CTX_KEY: InjectionKey<NoteTreeContext> = Symbol('NOTE_TREE_CTX_KEY')
