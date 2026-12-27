import type { ComputedRef, InjectionKey, Ref } from 'vue'
import type { DocNodeType, DocTreeNode, DropPosition } from '@/types/doc'

export interface ActiveDropState {
  targetId: string
  position: DropPosition
  allowed: boolean
  reason?: string
}

export interface DocTreeMoveEvent {
  nodeId: string
  targetParentId: string
  targetIndex: number
}

export interface DocTreeContext {
  bookId: ComputedRef<string>
  expandedIds: Ref<Set<string>>
  draggingId: Ref<string | null>
  dropState: Ref<ActiveDropState | null>
  moving: ComputedRef<boolean>
  toggleExpand: (nodeId: string) => void
  onDragStart: (nodeId: string, event: DragEvent) => void
  onDragEnd: () => void
  onRowDragOver: (node: DocTreeNode, position: DropPosition, event: DragEvent) => void
  onRowDragLeave: (nodeId: string) => void
  onRowDrop: (node: DocTreeNode, position: DropPosition, event: DragEvent) => void
  onRequestAddChild: (parent: DocTreeNode, nodeType: DocNodeType) => void
  onRequestEdit: (node: DocTreeNode) => void
  onRequestDelete: (node: DocTreeNode) => void
}

export const DOC_TREE_CONTEXT_KEY: InjectionKey<DocTreeContext> = Symbol('DOC_TREE_CONTEXT')
