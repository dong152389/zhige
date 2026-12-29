<script setup lang="ts">
import { onMounted, watch } from 'vue'
import { NConfigProvider, NDialogProvider, NMessageProvider, dateZhCN, zhCN } from 'naive-ui'
import AppBridge from '@/components/common/AppBridge.vue'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import { useThemeStore } from '@/stores/theme'

/**
 * 知阁前端根组件：统一配置 Naive UI 主题与中文语言包，挂载消息/弹窗上下文桥接，
 * 并在登录态变化时刷新顶部一级专题菜单、在应用挂载时拉取站点基础信息。
 */
const authStore = useAuthStore()
const themeStore = useThemeStore()
const siteStore = useSiteStore()

watch(
  () => authStore.isAuthenticated,
  (authenticated) => {
    if (authenticated) {
      void siteStore.fetchSiteInfo(true)
      void siteStore.fetchTopSections(true)
    } else {
      siteStore.clearTopSections()
    }
  },
)

onMounted(() => {
  void siteStore.fetchSiteInfo()
})
</script>

<template>
  <NConfigProvider
    :theme="themeStore.naiveTheme"
    :theme-overrides="themeStore.naiveThemeOverrides"
    :locale="zhCN"
    :date-locale="dateZhCN"
  >
    <NMessageProvider>
      <NDialogProvider>
        <AppBridge>
          <RouterView />
        </AppBridge>
      </NDialogProvider>
    </NMessageProvider>
  </NConfigProvider>
</template>
