import type { NoteNodeType, NoteVisibility } from '@/types/note'

/** 回收站文档/目录节点条目（仅含 DIRECT 主动删除项） */
export interface RecycleNodeItem {
  id: string
  nodeType: NoteNodeType
  title: string
  slug: string
  visibility: NoteVisibility
  childCount: number
  deletedAt: string
  expiresAt: string
}
