import { getAccessToken, http } from '@/api/http'
import type { PageResult } from '@/types/api'
import type {
  HomeArticlesQuery,
  HomeData,
  RecentDoc,
  ShowcaseDoc,
  SiteInfo,
  UpdateSiteSettingsPayload,
} from '@/types/site'

/**
 * 获取站点基本信息（GET /api/site/info）
 *
 * @returns 站点标题、副标题、站长信息与顶栏外链配置
 */
export async function getSiteInfo(): Promise<SiteInfo> {
  return http.get<SiteInfo>('/site/info', {
    skipAuthRefresh: !getAccessToken(),
  })
}

/**
 * 获取首页聚合数据（GET /api/home）
 *
 * @returns 首页展示所需的站点信息、专题导览、分类标签云与最新文章
 */
export async function getHomeData(): Promise<HomeData> {
  return http.get<HomeData>('/home', {
    skipAuthRefresh: !getAccessToken(),
  })
}

/**
 * 按一级专题与二级子目录筛选首页导览文章（GET /api/home/section-docs）
 *
 * @param params 筛选参数，包含必填的 sectionId 以及可选的 subGroupId 与 limit
 * @returns 匹配专题范围的精选文档卡片列表
 */
export async function getHomeSectionDocs(params: {
  sectionId: string
  subGroupId?: string
  limit?: number
}): Promise<ShowcaseDoc[]> {
  const query: Record<string, string | number> = {
    sectionId: params.sectionId,
  }
  if (params.subGroupId?.trim()) {
    query.subGroupId = params.subGroupId.trim()
  }
  if (params.limit && params.limit > 0) {
    query.limit = params.limit
  }
  return http.get<ShowcaseDoc[]>('/home/section-docs', {
    params: query,
    skipAuthRefresh: !getAccessToken(),
  })
}

/**
 * 获取首页文章分页与分类/标签筛选结果（GET /api/home/articles）
 *
 * @param params 分类、标签及分页查询参数
 * @returns 文章分页结果
 */
export async function getHomeArticles(
  params: HomeArticlesQuery = {},
): Promise<PageResult<RecentDoc>> {
  const query: Record<string, string | number> = {}
  if (params.category?.trim()) {
    query.category = params.category.trim()
  }
  if (params.tag?.trim()) {
    query.tag = params.tag.trim()
  }
  if (params.page && params.page > 0) {
    query.page = params.page
  }
  if (params.size && params.size > 0) {
    query.size = params.size
  }
  return http.get<PageResult<RecentDoc>>('/home/articles', {
    params: query,
    skipAuthRefresh: !getAccessToken(),
  })
}

/**
 * 更新站点设置（PUT /api/site/settings）
 *
 * @param payload 站点名称、简介、图片上传上限及外链配置
 * @returns 更新后的最新站点基础信息
 */
export async function updateSiteSettings(payload: UpdateSiteSettingsPayload): Promise<SiteInfo> {
  return http.put<SiteInfo, UpdateSiteSettingsPayload>('/site/settings', payload)
}
