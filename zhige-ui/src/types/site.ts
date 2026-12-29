import type { NoteVisibility } from '@/types/note'

/** 顶栏自定义外链 */
export interface SiteNavLink {
  title: string
  url: string
}

/** 站点基础信息（GET /api/site/info） */
export interface SiteInfo {
  title: string
  tagline: string
  uploadMaxImageMb: number
  ownerNickname: string
  ownerAvatarUrl: string
  ownerBio: string
  navLinks: SiteNavLink[]
  /** 顶栏自定义展示与排序的一级专题 ID 列表；为 null 表示自动跟随目录树默认顺序 */
  navSectionIds: string[] | null
}

/** 首页三栏导览中的二级子分组 */
export interface ShowcaseSubGroup {
  id: string
  title: string
  slug: string
  docCount: number
  firstDocSlug: string | null
}

/** 首页三栏导览中的精选笔记卡片 */
export interface ShowcaseDoc {
  id: string
  slug: string
  title: string
  excerpt: string
  category: string
  subGroupId: string
  subGroupTitle: string
  wordCount: number
  lastPublishedAt: string | null
}

/** 首页三栏导览中的一级专题 */
export interface HomeShowcaseSection {
  id: string
  title: string
  slug: string
  nodeType: string
  firstDocSlug: string | null
  docCount: number
  subPreview: string
  subGroups: ShowcaseSubGroup[]
  featuredDocs: ShowcaseDoc[]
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
  showcaseSections: HomeShowcaseSection[]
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
  navLinks?: SiteNavLink[]
  /** 是否启用顶栏专题自定义展示与排序；传 false 恢复默认自动跟随目录树 */
  useCustomNavSections?: boolean
  /** 自定义顶栏专题 ID 列表（按展示顺序排列） */
  navSectionIds?: string[]
}
