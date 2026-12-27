import { ref } from 'vue'
import { defineStore } from 'pinia'
import { getNoteTree } from '@/api/notes'
import { getSiteInfo, updateSiteSettings } from '@/api/site'
import type { NoteTreeNode } from '@/types/note'
import type { SiteInfo, SiteNavLink, UpdateSiteSettingsPayload } from '@/types/site'
import { extractTopSections, type TopSectionItem } from '@/utils/docTree'
import { isSafeExternalUrl } from '@/utils/format'

const DEFAULT_SITE_INFO: SiteInfo = {
  title: '知阁',
  tagline: '记录思考、技术沉淀与系统设计笔记',
  uploadMaxImageMb: 10,
  ownerNickname: '站长',
  ownerAvatarUrl: '',
  ownerBio: '',
  navLinks: [],
}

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

export const useSiteStore = defineStore('site', () => {
  const site = ref<SiteInfo>({ ...DEFAULT_SITE_INFO, navLinks: [] })
  const loaded = ref<boolean>(false)
  const topSections = ref<TopSectionItem[]>([])
  const topSectionsLoaded = ref<boolean>(false)
  const activeSectionId = ref<string | null>(null)
  let pendingFetch: Promise<SiteInfo> | null = null
  let pendingSectionsFetch: Promise<TopSectionItem[]> | null = null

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

  function setTopSectionsFromTree(tree: NoteTreeNode[]): void {
    topSections.value = extractTopSections(tree)
    topSectionsLoaded.value = true
  }

  function setActiveSectionId(sectionId: string | null): void {
    activeSectionId.value = sectionId
  }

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
