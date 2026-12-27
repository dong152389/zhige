import type { DropPosition, TocItem } from '@/types/doc'

export type { DropPosition, TocItem }

/** 目录节点类型：文档（DOC）、分组（GROUP）或外链（LINK） */
export type NoteNodeType = 'DOC' | 'GROUP' | 'LINK'
/** 文档可见性：公开（PUBLIC）或私密（PRIVATE） */
export type NoteVisibility = 'PUBLIC' | 'PRIVATE'

/** 目录节点类型对应的中文展示文案映射 */
export const NOTE_NODE_TYPE_LABELS: Record<NoteNodeType, string> = {
  DOC: '文档',
  GROUP: '分组',
  LINK: '外链',
}

/** 文档可见性对应的中文展示文案映射 */
export const NOTE_VISIBILITY_LABELS: Record<NoteVisibility, string> = {
  PUBLIC: '公开',
  PRIVATE: '私密',
}

/** 目录树节点（冷热分离，不含正文） */
export interface NoteTreeNode {
  id: string
  parentId: string
  nodeType: NoteNodeType
  slug: string
  title: string
  externalUrl: string | null
  visibility: NoteVisibility
  category: string
  tags: string[]
  sortOrder: number
  depth: number
  isPublished: boolean
  hasUnpublishedChanges: boolean
  currentVersionNo: number
  wordCount: number
  readable: boolean
  lastPublishedAt: string | null
  updatedAt: string
  children: NoteTreeNode[]
}

/** 面包屑项 */
export interface NoteBreadcrumb {
  title: string
  slug: string
  readable: boolean
}

/** 上下篇导航链接 */
export interface NoteNavLink {
  id: string
  slug: string
  title: string
}

/** 文章阅读详情（GET /api/notes/by-slug/{slug}） */
export interface NoteDetail {
  id: string
  slug: string
  title: string
  content: string
  toc: TocItem[]
  visibility: NoteVisibility
  category: string
  tags: string[]
  isPublished: boolean
  hasUnpublishedChanges: boolean
  currentVersionNo: number
  wordCount: number
  excerpt: string
  lastPublishedAt: string | null
  updatedAt: string
  breadcrumbs: NoteBreadcrumb[]
  prevDoc: NoteNavLink | null
  nextDoc: NoteNavLink | null
}

/** 文档草稿与编辑态详情（GET /api/notes/{docId}/draft） */
export interface NoteDraft {
  id: string
  slug: string
  title: string
  visibility: NoteVisibility
  category: string
  tags: string[]
  draftContent: string
  publishedContent: string | null
  isPublished: boolean
  hasUnpublishedChanges: boolean
  currentVersionNo: number
  wordCount: number
  lastPublishedAt: string | null
  updatedAt: string
}

/** 站内已有分类与标签候选（GET /api/notes/taxonomies） */
export interface NoteTaxonomies {
  categories: string[]
  tags: string[]
}

/** 发布文档响应（POST /api/notes/{docId}/publish） */
export interface NotePublishResult {
  id: string
  slug: string
  versionNo: number
  wordCount: number
  excerpt: string
  lastPublishedAt: string
  publishedToc: TocItem[]
}

/** 历史版本摘要（不含正文） */
export interface NoteVersionSummary {
  id: string
  docId: string
  versionNo: number
  title: string
  changeLog: string
  creatorId: string
  createdAt: string
}

/** 历史版本详情（含正文，用于 Diff） */
export interface NoteVersionDetail {
  id: string
  docId: string
  versionNo: number
  title: string
  content: string
  changeLog: string
  creatorId: string
  createdAt: string
}

/** 新建目录节点请求参数 */
export interface CreateNoteNodePayload {
  parentId?: string
  nodeType: NoteNodeType
  title: string
  slug?: string
  externalUrl?: string
  visibility?: NoteVisibility
  category?: string
  tags?: string[]
}

/** 更新目录节点请求参数 */
export interface UpdateNoteNodePayload {
  title: string
  slug?: string
  externalUrl?: string
  visibility?: NoteVisibility
  category?: string
  tags?: string[]
}

/** 移动目录节点请求参数 */
export interface MoveNoteNodePayload {
  targetParentId: string
  targetIndex: number
}

/** 保存文档草稿请求参数 */
export interface SaveNoteDraftPayload {
  title?: string
  content: string
  visibility?: NoteVisibility
  category?: string
  tags?: string[]
}

/** 发布文档请求参数 */
export interface PublishNotePayload {
  changeLog?: string
  visibility?: NoteVisibility
  category?: string
  tags?: string[]
}
