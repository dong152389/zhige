import type { InjectionKey, Ref } from 'vue'
import type { DropPosition, NoteTreeNode } from '@/types/note'

export interface DropIndicatorState {
  targetId: string
  position: DropPosition
  allowed: boolean
  reason?: string
}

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
  confirmDeleteNode: (node: NoteTreeNode) => void
  startDrag: (nodeId: string) => void
  updateDragOver: (targetId: string, position: DropPosition) => void
  clearDrag: () => void
  commitDrop: (targetId: string, position: DropPosition) => void
}

export const NOTE_TREE_CTX_KEY: InjectionKey<NoteTreeContext> = Symbol('NOTE_TREE_CTX_KEY')
