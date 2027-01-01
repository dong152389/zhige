<script setup lang="ts">
import { computed, onMounted, watch } from 'vue'
import { useRoute } from 'vue-router'
import { NConfigProvider, NDialogProvider, NMessageProvider, dateZhCN, zhCN } from 'naive-ui'
import AppBridge from '@/components/common/AppBridge.vue'
import AiAssistantDock from '@/components/ai/AiAssistantDock.vue'
import { useAiStore } from '@/stores/ai'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import { useThemeStore } from '@/stores/theme'

/**
 * 知阁前端根组件：统一配置 Naive UI 主题与中文语言包，挂载消息/弹窗上下文桥接，
 * 协调全站门户内容区与右侧并排停靠 AI 分栏的宽度让位，并在登录态变化时刷新站点数据。
 */
const route = useRoute()
const authStore = useAuthStore()
const themeStore = useThemeStore()
const siteStore = useSiteStore()
const aiStore = useAiStore()

/** 允许启用门户 AI 右侧停靠分栏的路由名称集合 */
const PORTAL_AI_ROUTES = new Set(['home', 'notes-index', 'note-detail'])

/** 当前桌面端是否应为右侧停靠 AI 分栏预留并排空间 */
const isAiDockedActive = computed(() => {
  const name = typeof route.name === 'string' ? route.name : ''
  return (
    authStore.isAuthenticated &&
    !authStore.mustChangeCredentials &&
    PORTAL_AI_ROUTES.has(name) &&
    aiStore.meta.enabled &&
    !aiStore.editorActive &&
    aiStore.isDockedOpen
  )
})

/** 将动态拖拽后的停靠宽度通过 CSS 变量同步给全站主视口容器 */
const workspaceShellStyle = computed<Record<string, string>>(() => ({
  '--zg-ai-dock-width': `${aiStore.dockWidth}px`,
}))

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
          <div
            class="zg-workspace-shell"
            :class="{
              'is-ai-docked': isAiDockedActive,
              'is-ai-resizing': aiStore.isResizingDock,
            }"
            :style="workspaceShellStyle"
          >
            <RouterView />
          </div>
          <AiAssistantDock />
        </AppBridge>
      </NDialogProvider>
    </NMessageProvider>
  </NConfigProvider>
</template>

<style scoped>
.zg-workspace-shell {
  min-height: 100vh;
  min-width: 0;
  box-sizing: border-box;
  transition: padding-right 200ms var(--zg-ease);
}

.zg-workspace-shell.is-ai-resizing {
  transition: none;
  user-select: none;
}

@media (min-width: 1024px) {
  .zg-workspace-shell.is-ai-docked {
    padding-right: var(--zg-ai-dock-width, 408px);
  }
}
</style>
