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

/** 分类 / 标签统计项 */
export interface TaxonomyCount {
  name: string
  count: number
}

/** 首页最新文章条目 */
export interface RecentDoc {
  id: string
  slug: string
  title: string
  excerpt: string
  visibility: NoteVisibility
  category: string
  tags: string[]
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
  articleCategories: TaxonomyCount[]
  tagCloud: TaxonomyCount[]
  recentDocs: RecentDoc[]
}

/** 首页文章分页与筛选参数（GET /api/home/articles） */
export interface HomeArticlesQuery {
  category?: string
  tag?: string
  page?: number
  size?: number
}

/** 更新站点设置请求参数（PUT /api/site/settings） */
export interface UpdateSiteSettingsPayload {
  title: string
  tagline: string
  uploadMaxImageMb: number
}
