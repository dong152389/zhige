import { ref } from 'vue'
import { defineStore } from 'pinia'
import { getNoteTree } from '@/api/notes'
import { getSiteInfo, updateSiteSettings } from '@/api/site'
import type { NoteTreeNode } from '@/types/note'
import type { SiteInfo, SiteNavLink, UpdateSiteSettingsPayload } from '@/types/site'
import { extractTopSections, type TopSectionItem } from '@/utils/docTree'
import { isSafeExternalUrl } from '@/utils/format'

/** 站点基础信息的默认兜底配置 */
const DEFAULT_SITE_INFO: SiteInfo = {
  title: '知阁',
  tagline: '记录思考、技术沉淀与系统设计笔记',
  uploadMaxImageMb: 10,
  ownerNickname: '站长',
  ownerAvatarUrl: '',
  ownerBio: '',
  navLinks: [],
}

/**
 * 清洗并限制顶栏自定义外链：仅保留合法 HTTP/HTTPS 链接且最多 6 条。
 *
 * @param raw 原始外链配置数组
 * @returns 规范化后的安全外链列表
 */
function normalizeNavLinks(raw?: SiteNavLink[] | null): SiteNavLink[] {
  if (!Array.isArray(raw)) return []
  return raw
    .filter(
      (link): link is SiteNavLink =>
        Boolean(link && typeof link.title === 'string' && typeof link.url === 'string'),
    )
    .map((link) => ({
      title: link.title.trim(),
      url: link.url.trim(),
    }))
    .filter((link) => link.title.length > 0 && isSafeExternalUrl(link.url))
    .slice(0, 6)
}

/**
 * 站点元信息与顶层专题导航 Store，负责加载站点配置、提取顶部专题菜单及保存站点设置。
 */
export const useSiteStore = defineStore('site', () => {
  const site = ref<SiteInfo>({ ...DEFAULT_SITE_INFO, navLinks: [] })
  const loaded = ref<boolean>(false)
  const topSections = ref<TopSectionItem[]>([])
  const topSectionsLoaded = ref<boolean>(false)
  const activeSectionId = ref<string | null>(null)
  let pendingFetch: Promise<SiteInfo> | null = null
  let pendingSectionsFetch: Promise<TopSectionItem[]> | null = null

  /**
   * 合并并应用站点基础信息到响应式状态，缺失字段使用默认值兜底。
   *
   * @param info 服务端返回的站点信息
   */
  function applySiteInfo(info: SiteInfo): void {
    site.value = {
      title: info.title?.trim() || DEFAULT_SITE_INFO.title,
      tagline: info.tagline ?? '',
      uploadMaxImageMb: info.uploadMaxImageMb || DEFAULT_SITE_INFO.uploadMaxImageMb,
      ownerNickname: info.ownerNickname?.trim() || DEFAULT_SITE_INFO.ownerNickname,
      ownerAvatarUrl: info.ownerAvatarUrl ?? '',
      ownerBio: info.ownerBio ?? '',
      navLinks: normalizeNavLinks(info.navLinks),
    }
    loaded.value = true
  }

  /**
   * 根据全站目录树提取并更新顶部专题导览列表。
   *
   * @param tree 全站目录树根节点列表
   */
  function setTopSectionsFromTree(tree: NoteTreeNode[]): void {
    topSections.value = extractTopSections(tree)
    topSectionsLoaded.value = true
  }

  /**
   * 设置当前激活的一级专题 ID。
   *
   * @param sectionId 激活专题 ID，无激活项时传 null
   */
  function setActiveSectionId(sectionId: string | null): void {
    activeSectionId.value = sectionId
  }

  /**
   * 拉取站点基础信息（支持缓存与并发请求去重）。
   *
   * @param force 是否忽略缓存强制重新拉取
   * @returns 当前站点基础信息
   */
  async function fetchSiteInfo(force = false): Promise<SiteInfo> {
    if (loaded.value && !force) {
      return site.value
    }
    if (pendingFetch) {
      return pendingFetch
    }

    pendingFetch = getSiteInfo()
      .then((info) => {
        applySiteInfo(info)
        return site.value
      })
      .catch(() => {
        loaded.value = true
        return site.value
      })
      .finally(() => {
        pendingFetch = null
      })

    return pendingFetch
  }

  /**
   * 拉取目录树并更新顶部一级专题列表（支持缓存与并发请求去重）。
   *
   * @param force 是否忽略缓存强制重新拉取
   * @returns 顶部一级专题列表
   */
  async function fetchTopSections(force = false): Promise<TopSectionItem[]> {
    if (topSectionsLoaded.value && !force) {
      return topSections.value
    }
    if (pendingSectionsFetch && !force) {
      return pendingSectionsFetch
    }

    const request = getNoteTree()
      .then((tree) => {
        setTopSectionsFromTree(tree)
        return topSections.value
      })
      .catch(() => {
        topSectionsLoaded.value = true
        return topSections.value
      })
      .finally(() => {
        if (pendingSectionsFetch === request) {
          pendingSectionsFetch = null
        }
      })

    pendingSectionsFetch = request
    return request
  }

  /**
   * 提交并保存站点设置，成功后即时同步本地 Store 状态。
   *
   * @param payload 待保存的站点设置参数
   * @returns 更新后的站点基础信息
   */
  async function saveSettings(payload: UpdateSiteSettingsPayload): Promise<SiteInfo> {
    const updated = await updateSiteSettings(payload)
    applySiteInfo(updated)
    return site.value
  }

  return {
    site,
    loaded,
    topSections,
    topSectionsLoaded,
    activeSectionId,
    applySiteInfo,
    setTopSectionsFromTree,
    setActiveSectionId,
    fetchSiteInfo,
    fetchTopSections,
    saveSettings,
  }
})
