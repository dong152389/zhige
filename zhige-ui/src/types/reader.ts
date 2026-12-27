import type { TocItem } from '@/types/doc'

/** 加密知识库密码验证页脱敏预览信息（随 40302 BOOK_PASSWORD_REQUIRED 返回） */
export interface BookPasswordTeaser {
  bookId: string
  slug: string
  name: string
  description: string
  coverUrl: string
  category: string
  ownerUsername: string
  ownerNickname: string
  ownerAvatarUrl: string
}

/** 阅读端知识库公开元信息 */
export interface PublicBookMeta {
  id: string
  slug: string
  name: string
  description: string
  coverUrl: string
  category: string
  visibility: 'PUBLIC' | 'PASSWORD' | 'PRIVATE'
  likeCount: number
  starCount: number
  viewCount: number
  docCount: number
  liked: boolean
  starred: boolean
  isOwner: boolean
  ownerUsername: string
  ownerNickname: string
  ownerAvatarUrl: string
  updatedAt: string
}

/** 阅读端可见目录树节点 */
export interface PublicDocTreeNode {
  id: string
  parentId: string
  nodeType: 'DOC' | 'GROUP' | 'LINK'
  slug: string
  title: string
  externalUrl: string | null
  depth: number
  readable: boolean
  children: PublicDocTreeNode[]
}

/** 阅读端知识库入口响应 */
export interface PublicBookReader {
  book: PublicBookMeta
  firstDocSlug: string | null
  tree: PublicDocTreeNode[]
}

/** 加密知识库密码校验结果 */
export interface VerifyBookPasswordResult {
  bookAccessToken: string
  expiresIn: number
}

/** 阅读页文档面包屑项 */
export interface DocBreadcrumb {
  title: string
  slug: string
  readable: boolean
}

/** 阅读页底部上下篇导航项 */
export interface DocNavLink {
  id: string
  slug: string
  title: string
}

/** 阅读端已发布文档详情 */
export interface PublicDocDetail {
  id: string
  bookId: string
  slug: string
  title: string
  content: string
  toc: TocItem[]
  wordCount: number
  currentVersionNo: number
  lastPublishedAt: string | null
  updatedAt: string
  breadcrumbs: DocBreadcrumb[]
  prevDoc: DocNavLink | null
  nextDoc: DocNavLink | null
}

/** 运行时安全收窄 40302 携带的脱敏知识库信息 */
export function parseBookPasswordTeaser(data: unknown): BookPasswordTeaser | null {
  if (typeof data !== 'object' || data === null) return null
  const candidate = data as Record<string, unknown>
  if (typeof candidate.name !== 'string' || typeof candidate.ownerUsername !== 'string') {
    return null
  }
  return {
    bookId: typeof candidate.bookId === 'string' ? candidate.bookId : '',
    slug: typeof candidate.slug === 'string' ? candidate.slug : '',
    name: candidate.name,
    description: typeof candidate.description === 'string' ? candidate.description : '',
    coverUrl: typeof candidate.coverUrl === 'string' ? candidate.coverUrl : '',
    category: typeof candidate.category === 'string' ? candidate.category : '',
    ownerUsername: candidate.ownerUsername,
    ownerNickname: typeof candidate.ownerNickname === 'string' ? candidate.ownerNickname : '',
    ownerAvatarUrl: typeof candidate.ownerAvatarUrl === 'string' ? candidate.ownerAvatarUrl : '',
  }
}
