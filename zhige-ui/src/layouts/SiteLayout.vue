<script setup lang="ts">
/**
 * 全站通用门面与管理页外层布局组件。
 * 包含顶部导航栏、主体内容插槽、极简页脚与全局搜索弹窗。
 */
import { ref } from 'vue'
import SearchModal from '@/components/common/SearchModal.vue'
import SiteHeader from '@/components/common/SiteHeader.vue'
import { useSiteStore } from '@/stores/site'

const siteStore = useSiteStore()
const searchOpen = ref(false)
</script>

<template>
  <div class="zg-page-stage min-h-screen flex flex-col text-ink-primary">
    <SiteHeader @open-search="searchOpen = true" />

    <main class="flex-1">
      <slot :open-search="() => (searchOpen = true)" />
    </main>

    <footer class="sl-footer">
      <div class="mx-auto flex max-w-[1200px] flex-col items-center justify-between gap-2.5 px-4 py-7 text-[12.5px] text-ink-faint sm:flex-row sm:px-6">
        <p class="font-medium text-ink-muted">{{ siteStore.site.title }} · 个人笔记与技术博客</p>
        <div class="flex items-center gap-5">
          <RouterLink to="/" class="transition-colors hover:text-ink-primary">首页</RouterLink>
          <RouterLink to="/notes" class="transition-colors hover:text-ink-primary">全部笔记</RouterLink>
          <button
            type="button"
            class="border-0 bg-transparent p-0 text-[12.5px] text-ink-faint cursor-pointer transition-colors hover:text-ink-primary"
            @click="searchOpen = true"
          >
            搜索 (Ctrl+K)
          </button>
        </div>
      </div>
    </footer>

    <SearchModal v-model:open="searchOpen" />
  </div>
</template>

<style scoped>
.sl-footer {
  margin-top: 24px;
  border-top: 1px solid var(--zg-border-subtle);
  background-color: rgba(15, 23, 42, 0.02);
  transition: var(--zg-theme-transition);
}

.dark .sl-footer {
  background-color: rgba(0, 0, 0, 0.24);
}
</style>
