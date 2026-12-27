import type { DocNodeType } from '@/types/doc'
import type { BookVisibility } from '@/types/kb'

export type RecycleItemType = 'BOOK' | 'NODE'

/** 回收站知识库条目 */
export interface RecycleBookItem {
  id: string
  slug: string
  name: string
  description: string
  visibility: BookVisibility
  deletedAt: string
  expiresAt: string
}

/** 回收站文档/目录节点条目（仅含 DIRECT 主动删除项） */
export interface RecycleNodeItem {
  id: string
  bookId: string
  bookName: string
  nodeType: DocNodeType
  title: string
  slug: string
  childCount: number
  deletedAt: string
  expiresAt: string
}

/** 回收站聚合响应（GET /api/recycle） */
export interface RecycleBinData {
  books: RecycleBookItem[]
  nodes: RecycleNodeItem[]
}
