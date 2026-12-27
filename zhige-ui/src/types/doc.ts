export type DocNodeType = 'DOC' | 'GROUP' | 'LINK'

export const DOC_NODE_TYPE_LABELS: Record<DocNodeType, string> = {
  DOC: '文档',
  GROUP: '分组',
  LINK: '外链',
}

/** 知识库目录树节点（冷热分离，不含正文） */
export interface DocTreeNode {
  id: string
  bookId: string
  parentId: string
  nodeType: DocNodeType
  slug: string
  title: string
  externalUrl: string | null
  sortOrder: number
  depth: number
  isPublished: boolean
  hasUnpublishedChanges: boolean
  currentVersionNo: number
  wordCount: number
  lastPublishedAt: string | null
  updatedAt: string
  children: DocTreeNode[]
}

/** 新建目录节点请求参数 */
export interface CreateDocNodePayload {
  parentId?: string
  nodeType: DocNodeType
  title: string
  slug?: string
  externalUrl?: string
}

/** 更新目录节点请求参数 */
export interface UpdateDocNodePayload {
  title: string
  slug?: string
  externalUrl?: string
}

/** 移动目录节点请求参数 */
export interface MoveDocNodePayload {
  targetParentId: string
  targetIndex: number
}

export type DropPosition = 'before' | 'inside' | 'after'

/** 文档标题大纲项（H2–H4） */
export interface TocItem {
  id: string
  title: string
  level: number
}

/** 文档草稿与编辑态详情（GET /api/docs/{docId}/draft） */
export interface DocDraft {
  id: string
  bookId: string
  bookName: string
  bookSlug: string
  ownerUsername: string
  slug: string
  title: string
  draftContent: string
  publishedContent: string | null
  isPublished: boolean
  hasUnpublishedChanges: boolean
  currentVersionNo: number
  wordCount: number
  lastPublishedAt: string | null
  updatedAt: string
}

/** 保存文档草稿请求参数 */
export interface SaveDocDraftPayload {
  title?: string
  content: string
}

/** 发布文档请求参数 */
export interface PublishDocPayload {
  changeLog?: string
}

/** 发布文档结果（POST /api/docs/{docId}/publish） */
export interface DocPublishResult {
  id: string
  versionNo: number
  wordCount: number
  lastPublishedAt: string
  publishedToc: TocItem[]
}

/** 文档历史版本摘要（列表，不含正文） */
export interface DocVersionSummary {
  id: string
  docId: string
  versionNo: number
  title: string
  changeLog: string
  creatorId: string
  createdAt: string
}

/** 文档历史版本详情（含正文，用于 Diff） */
export interface DocVersionDetail {
  id: string
  docId: string
  versionNo: number
  title: string
  content: string
  changeLog: string
  creatorId: string
  createdAt: string
}

/** 文件上传响应（POST /api/files/upload） */
export interface FileUploadResult {
  id: string
  url: string
  originalName: string
  mimeType: string
  sizeBytes: number
}
