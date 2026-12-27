<script setup lang="ts">
import { ref } from 'vue'
import { useRoute } from 'vue-router'
import {
  ArrowLeft,
  BookOpen,
  Menu,
  Search,
  Settings,
  ShieldCheck,
  Star,
  Trash2,
  X,
} from 'lucide-vue-next'
import BrandMark from '@/components/common/BrandMark.vue'
import ThemeToggle from '@/components/common/ThemeToggle.vue'
import SearchModal from '@/components/common/SearchModal.vue'
import UserMenu from '@/components/common/UserMenu.vue'
import { useAuthStore } from '@/stores/auth'

withDefaults(
  defineProps<{
    title?: string
    subtitle?: string
  }>(),
  {
    title: '个人工作台',
    subtitle: '',
  },
)

const route = useRoute()
const authStore = useAuthStore()
const searchOpen = ref(false)
const mobileMenuOpen = ref(false)

const navItems = [
  { label: '我的知识库', to: '/workspace', icon: BookOpen, match: ['workspace-home', 'workspace-book'] },
  { label: '我的收藏', to: '/workspace/starred', icon: Star, match: ['workspace-starred'] },
  { label: '回收站', to: '/workspace/recycle', icon: Trash2, match: ['workspace-recycle'] },
  { label: '账号设置', to: '/workspace/settings', icon: Settings, match: ['workspace-settings'] },
]

function isNavActive(matches: string[]): boolean {
  return matches.includes(String(route.name ?? ''))
}
</script>

<template>
  <div class="min-h-screen flex bg-canvas text-ink-primary">
    <!-- 移动端遮罩 -->
    <div
      v-if="mobileMenuOpen"
      class="fixed inset-0 z-40 bg-[var(--zg-overlay-bg)] lg:hidden"
      @click="mobileMenuOpen = false"
    />

    <!-- 侧边栏 -->
    <aside
      class="fixed inset-y-0 left-0 z-50 flex w-[236px] flex-col border-r border-line bg-subtle transition-transform duration-200 lg:sticky lg:top-0 lg:h-screen lg:translate-x-0"
      :class="mobileMenuOpen ? 'translate-x-0' : '-translate-x-full'"
    >
      <div class="flex h-[56px] items-center justify-between px-4 border-b border-line-subtle">
        <RouterLink to="/" class="inline-flex items-center">
          <BrandMark :size="22" show-label />
        </RouterLink>
        <button
          type="button"
          class="inline-flex h-8 w-8 items-center justify-center rounded-control text-ink-muted hover:bg-[var(--zg-bg-hover)] lg:hidden cursor-pointer"
          aria-label="关闭侧栏"
          @click="mobileMenuOpen = false"
        >
          <X :size="16" />
        </button>
      </div>

      <nav class="flex-1 px-3 py-4 space-y-1" aria-label="工作台导航">
        <RouterLink
          v-for="item in navItems"
          :key="item.to"
          :to="item.to"
          class="flex items-center gap-2.5 rounded-control px-3 py-2 text-[13.5px] font-medium transition-colors"
          :class="
            isNavActive(item.match)
              ? 'bg-accent-soft text-accent-text'
              : 'text-ink-secondary hover:bg-[var(--zg-bg-hover)] hover:text-ink-primary'
          "
          @click="mobileMenuOpen = false"
        >
          <component :is="item.icon" :size="16" :stroke-width="1.85" />
          <span>{{ item.label }}</span>
        </RouterLink>
      </nav>

      <div class="border-t border-line-subtle px-3 py-3 space-y-1">
        <RouterLink
          v-if="authStore.isAdmin"
          to="/admin"
          class="flex items-center gap-2.5 rounded-control px-3 py-2 text-[13px] font-medium text-ink-muted transition-colors hover:bg-[var(--zg-bg-hover)] hover:text-ink-primary"
          @click="mobileMenuOpen = false"
        >
          <ShieldCheck :size="15" :stroke-width="1.85" />
          <span>治理后台</span>
        </RouterLink>
        <RouterLink
          to="/"
          class="flex items-center gap-2.5 rounded-control px-3 py-2 text-[13px] font-medium text-ink-secondary transition-colors hover:bg-[var(--zg-bg-hover)] hover:text-ink-primary"
          @click="mobileMenuOpen = false"
        >
          <ArrowLeft :size="15" :stroke-width="1.85" />
          <span>返回发现广场</span>
        </RouterLink>
      </div>
    </aside>

    <!-- 主区域 -->
    <div class="flex min-w-0 flex-1 flex-col">
      <header class="zg-glass-header sticky top-0 z-30 flex items-center justify-between gap-4 px-4 sm:px-6">
        <div class="flex items-center gap-3 min-w-0">
          <button
            type="button"
            class="inline-flex h-8 w-8 items-center justify-center rounded-control border border-line text-ink-secondary hover:text-ink-primary lg:hidden cursor-pointer"
            aria-label="打开工作台菜单"
            @click="mobileMenuOpen = true"
          >
            <Menu :size="16" />
          </button>
          <div class="flex items-baseline gap-2.5 min-w-0">
            <h1 class="truncate text-[15px] font-semibold tracking-tight text-ink-primary">
              {{ title }}
            </h1>
            <span v-if="subtitle" class="hidden truncate text-[12.5px] text-ink-muted sm:inline">
              {{ subtitle }}
            </span>
          </div>
        </div>

        <div class="flex items-center gap-2">
          <button
            type="button"
            class="inline-flex h-[34px] items-center gap-2 rounded-control border border-line bg-subtle px-2.5 text-[12.5px] text-ink-muted hover:border-line-strong hover:text-ink-primary transition-colors cursor-pointer"
            @click="searchOpen = true"
          >
            <Search :size="14" />
            <span class="hidden sm:inline">快捷搜索</span>
            <kbd class="hidden sm:inline rounded border border-line bg-elevated px-1.5 py-0.5 font-mono text-[10px] text-ink-faint leading-none">
              Ctrl K
            </kbd>
          </button>
          <ThemeToggle />
          <slot name="header-actions" />
          <UserMenu v-if="authStore.isAuthenticated" />
        </div>
      </header>

      <main class="flex-1 px-4 py-6 sm:px-6 lg:px-8">
        <div class="mx-auto max-w-[1080px]">
          <slot />
        </div>
      </main>
    </div>

    <SearchModal v-model:open="searchOpen" scope-label="工作台" />
  </div>
</template>
