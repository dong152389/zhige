<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { Menu, Search } from 'lucide-vue-next'
import AccountMenu from '@/components/common/AccountMenu.vue'
import BrandMark from '@/components/common/BrandMark.vue'
import ThemeToggle from '@/components/common/ThemeToggle.vue'
import { useSiteStore } from '@/stores/site'

withDefaults(
  defineProps<{
    showSidebarToggle?: boolean
    fluid?: boolean
  }>(),
  {
    showSidebarToggle: false,
    fluid: false,
  },
)

const emit = defineEmits<{
  (e: 'open-search'): void
  (e: 'toggle-sidebar'): void
}>()

const route = useRoute()
const siteStore = useSiteStore()

const isHomeActive = computed(() => route.path === '/')
const isNotesActive = computed(() => route.path === '/notes' || route.path.startsWith('/notes/'))
</script>

<template>
  <header class="zg-glass-header sticky top-0 z-40">
    <div
      class="mx-auto flex h-full items-center justify-between gap-3 px-4 sm:px-6"
      :class="fluid ? 'max-w-[1600px]' : 'max-w-[1200px]'"
    >
      <!-- 左侧：移动端目录抽屉触发 + Logo/站点名 + 极简导航 -->
      <div class="flex min-w-0 items-center gap-4 sm:gap-6">
        <div class="flex min-w-0 items-center gap-2">
          <button
            v-if="showSidebarToggle"
            type="button"
            class="header-icon-btn lg:hidden"
            aria-label="打开目录"
            @click="emit('toggle-sidebar')"
          >
            <Menu :size="17" :stroke-width="1.85" />
          </button>

          <RouterLink
            to="/"
            class="inline-flex min-w-0 items-center rounded-md py-1 transition-opacity hover:opacity-85"
          >
            <BrandMark :size="24" :label="siteStore.site.title" show-label />
          </RouterLink>
        </div>

        <nav class="hidden items-center gap-1 sm:flex" aria-label="主导航">
          <RouterLink
            to="/"
            class="header-nav-link"
            :class="{ 'is-active': isHomeActive }"
          >
            首页
          </RouterLink>
          <RouterLink
            to="/notes"
            class="header-nav-link"
            :class="{ 'is-active': isNotesActive }"
          >
            笔记
          </RouterLink>
        </nav>
      </div>

      <!-- 右侧：Ctrl+K 搜索 + 主题切换 + 账户头像 -->
      <div class="flex shrink-0 items-center gap-2">
        <button
          type="button"
          class="header-search-btn"
          aria-label="搜索笔记"
          @click="emit('open-search')"
        >
          <Search :size="14" :stroke-width="1.9" class="text-ink-faint shrink-0" />
          <span class="hidden sm:inline">搜索笔记…</span>
          <kbd class="header-kbd hidden sm:inline-flex">Ctrl K</kbd>
        </button>

        <ThemeToggle />

        <div class="pl-0.5">
          <AccountMenu />
        </div>
      </div>
    </div>
  </header>
</template>

<style scoped>
.header-nav-link {
  display: inline-flex;
  align-items: center;
  height: 30px;
  padding: 0 10px;
  border-radius: var(--zg-radius-sm);
  font-size: 13.5px;
  font-weight: 500;
  color: var(--zg-text-muted);
  transition: background-color 140ms var(--zg-ease), color 140ms var(--zg-ease);
}

.header-nav-link:hover {
  color: var(--zg-text-primary);
  background-color: var(--zg-bg-hover);
}

.header-nav-link.is-active {
  color: var(--zg-text-primary);
  font-weight: 600;
  background-color: var(--zg-bg-muted);
}

.header-icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: var(--zg-radius-md);
  border: 1px solid transparent;
  background: transparent;
  color: var(--zg-text-secondary);
  cursor: pointer;
  transition: background-color 140ms var(--zg-ease), color 140ms var(--zg-ease),
    border-color 140ms var(--zg-ease);
}

.header-icon-btn:hover {
  background-color: var(--zg-bg-hover);
  border-color: var(--zg-border-default);
  color: var(--zg-text-primary);
}

.header-search-btn {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 32px;
  padding: 0 9px;
  border-radius: var(--zg-radius-md);
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-muted);
  font-size: 12.5px;
  cursor: pointer;
  transition: border-color 140ms var(--zg-ease), background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

@media (min-width: 640px) {
  .header-search-btn {
    padding: 0 7px 0 10px;
    min-width: 176px;
    justify-content: space-between;
  }
}

.header-search-btn:hover {
  border-color: var(--zg-border-strong);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-primary);
}

.header-kbd {
  align-items: center;
  height: 19px;
  padding: 0 5px;
  border-radius: 5px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  font-family: var(--zg-font-mono);
  font-size: 10.5px;
  font-weight: 500;
  color: var(--zg-text-faint);
  line-height: 1;
}
</style>
