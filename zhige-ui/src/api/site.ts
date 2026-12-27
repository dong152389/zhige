import { getAccessToken, http } from '@/api/http'
import type { HomeData, SiteInfo, UpdateSiteSettingsPayload } from '@/types/site'

/** 获取站点基本信息（GET /api/site/info） */
export async function getSiteInfo(): Promise<SiteInfo> {
  return http.get<SiteInfo>('/site/info', {
    skipAuthRefresh: !getAccessToken(),
  })
}

/** 获取首页聚合数据（GET /api/home） */
export async function getHomeData(): Promise<HomeData> {
  return http.get<HomeData>('/home', {
    skipAuthRefresh: !getAccessToken(),
  })
}

/** 更新站点设置（PUT /api/site/settings） */
export async function updateSiteSettings(payload: UpdateSiteSettingsPayload): Promise<SiteInfo> {
  return http.put<SiteInfo, UpdateSiteSettingsPayload>('/site/settings', payload)
}
