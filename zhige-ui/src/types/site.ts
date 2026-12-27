import type { NoteVisibility } from '@/types/note'

/** 站点基础信息（GET /api/site/info） */
export interface SiteInfo {
  title: string
  tagline: string
  uploadMaxImageMb: number
  ownerNickname: string
  ownerAvatarUrl: string
  ownerBio: string
}

/** 首页一级目录导览卡片 */
export interface HomeCategory {
  id: string
  title: string
  slug: string
  nodeType: 'DOC' | 'GROUP'
  docCount: number
  firstDocSlug: string | null
}

/** 首页最新文章条目 */
export interface RecentDoc {
  id: string
  slug: string
  title: string
  excerpt: string
  visibility: NoteVisibility
  parentPath: string[]
  wordCount: number
  lastPublishedAt: string | null
  updatedAt: string
}

/** 首页聚合响应（GET /api/home） */
export interface HomeData {
  site: SiteInfo
  firstDocSlug: string | null
  totalPublishedDocs: number
  topCategories: HomeCategory[]
  recentDocs: RecentDoc[]
}

/** 更新站点设置请求参数（PUT /api/site/settings） */
export interface UpdateSiteSettingsPayload {
  title: string
  tagline: string
  uploadMaxImageMb: number
}
