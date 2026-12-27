import { ref } from 'vue'
import { defineStore } from 'pinia'
import { getSiteInfo, updateSiteSettings } from '@/api/site'
import type { SiteInfo, UpdateSiteSettingsPayload } from '@/types/site'

const DEFAULT_SITE_INFO: SiteInfo = {
  title: '知阁',
  tagline: '记录思考、技术沉淀与系统设计笔记',
  uploadMaxImageMb: 10,
  ownerNickname: '站长',
  ownerAvatarUrl: '',
  ownerBio: '',
}

export const useSiteStore = defineStore('site', () => {
  const site = ref<SiteInfo>({ ...DEFAULT_SITE_INFO })
  const loaded = ref<boolean>(false)
  let pendingFetch: Promise<SiteInfo> | null = null

  function applySiteInfo(info: SiteInfo): void {
    site.value = {
      title: info.title?.trim() || DEFAULT_SITE_INFO.title,
      tagline: info.tagline ?? '',
      uploadMaxImageMb: info.uploadMaxImageMb || DEFAULT_SITE_INFO.uploadMaxImageMb,
      ownerNickname: info.ownerNickname?.trim() || DEFAULT_SITE_INFO.ownerNickname,
      ownerAvatarUrl: info.ownerAvatarUrl ?? '',
      ownerBio: info.ownerBio ?? '',
    }
    loaded.value = true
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

  async function saveSettings(payload: UpdateSiteSettingsPayload): Promise<SiteInfo> {
    const updated = await updateSiteSettings(payload)
    applySiteInfo(updated)
    return site.value
  }

  return {
    site,
    loaded,
    applySiteInfo,
    fetchSiteInfo,
    saveSettings,
  }
})
