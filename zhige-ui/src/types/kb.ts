export type BookVisibility = 'PUBLIC' | 'PASSWORD' | 'PRIVATE'

export type BookCategory = 'TECH' | 'PRODUCT' | 'DESIGN' | 'OPS' | 'AI' | 'LIFE' | 'OTHER'

export type BookAuditStatus = 'NORMAL' | 'TAKEDOWN'

export const BOOK_CATEGORY_LABELS: Record<BookCategory, string> = {
  TECH: '技术研发',
  PRODUCT: '产品思考',
  DESIGN: '设计美学',
  OPS: '运维架构',
  AI: '人工智能',
  LIFE: '生活随笔',
  OTHER: '其他',
}

export const BOOK_CATEGORY_OPTIONS: Array<{ label: string; value: BookCategory }> = (
  Object.keys(BOOK_CATEGORY_LABELS) as BookCategory[]
).map((key) => ({
  label: BOOK_CATEGORY_LABELS[key],
  value: key,
}))

export interface VisibilityMeta {
  label: string
  description: string
  tagType: 'success' | 'warning' | 'default'
}

export const BOOK_VISIBILITY_META: Record<BookVisibility, VisibilityMeta> = {
  PRIVATE: {
    label: '私有',
    description: '仅作者本人可见与管理',
    tagType: 'default',
  },
  PUBLIC: {
    label: '公开',
    description: '所有人可阅读，可选展示在发现广场',
    tagType: 'success',
  },
  PASSWORD: {
    label: '加密',
    description: '访客需输入访问密码后阅读',
    tagType: 'warning',
  },
}

export const BOOK_VISIBILITY_ORDER: BookVisibility[] = ['PRIVATE', 'PUBLIC', 'PASSWORD']

/** 知识库详情（对应后端 KbBookVO） */
export interface KbBook {
  id: string
  ownerId: string
  ownerUsername: string
  ownerNickname: string
  slug: string
  name: string
  description: string
  coverUrl: string
  category: BookCategory
  visibility: BookVisibility
  showInPlaza: boolean
  hasAccessPassword: boolean
  isFeatured: boolean
  auditStatus: BookAuditStatus
  likeCount: number
  starCount: number
  viewCount: number
  docCount: number
  liked: boolean
  starred: boolean
  createdAt: string
  updatedAt: string
}

/** 点赞 / 收藏切换响应 */
export interface InteractionStatus {
  liked: boolean
  starred: boolean
  likeCount: number
  starCount: number
}

/** 新建知识库请求参数 */
export interface CreateBookPayload {
  name: string
  slug: string
  description?: string
  coverUrl?: string
  category?: BookCategory
  visibility: BookVisibility
  showInPlaza?: boolean
  accessPassword?: string
}

/** 更新知识库请求参数 */
export interface UpdateBookPayload {
  name: string
  slug: string
  description?: string
  coverUrl?: string
  category?: BookCategory
  visibility: BookVisibility
  showInPlaza?: boolean
  accessPassword?: string
}

/** 管理后台知识库治理列表项（对应 GET /api/admin/books） */
export interface AdminBookItem {
  id: string
  slug: string
  name: string
  description: string
  category: BookCategory
  visibility: BookVisibility
  showInPlaza: boolean
  isFeatured: boolean
  auditStatus: BookAuditStatus
  likeCount: number
  starCount: number
  viewCount: number
  ownerId: string
  ownerUsername: string
  ownerNickname: string
  updatedAt: string
}

/** 管理后台知识库列表查询参数 */
export interface AdminBookQuery {
  page?: number
  size?: number
  keyword?: string
  auditStatus?: string | null
  visibility?: string | null
}

/** 管理后台知识库治理更新参数 */
export interface UpdateBookGovernancePayload {
  isFeatured?: boolean
  auditStatus?: BookAuditStatus
}
