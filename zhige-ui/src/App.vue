<script setup lang="ts">
import { onMounted } from 'vue'
import { NConfigProvider, NDialogProvider, NMessageProvider, dateZhCN, zhCN } from 'naive-ui'
import AppBridge from '@/components/common/AppBridge.vue'
import { useSiteStore } from '@/stores/site'
import { useThemeStore } from '@/stores/theme'

const themeStore = useThemeStore()
const siteStore = useSiteStore()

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
