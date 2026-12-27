<script setup lang="ts">
import { onMounted, watch } from 'vue'
import { NConfigProvider, NDialogProvider, NMessageProvider, dateZhCN, zhCN } from 'naive-ui'
import AppBridge from '@/components/common/AppBridge.vue'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import { useThemeStore } from '@/stores/theme'

const authStore = useAuthStore()
const themeStore = useThemeStore()
const siteStore = useSiteStore()

watch(
  () => authStore.isAuthenticated,
  () => {
    void siteStore.fetchTopSections(true)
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
