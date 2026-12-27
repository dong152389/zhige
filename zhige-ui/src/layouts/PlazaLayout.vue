<script setup lang="ts">
import { ref } from 'vue'
import { useRoute } from 'vue-router'
import { Search } from 'lucide-vue-next'
import BrandMark from '@/components/common/BrandMark.vue'
import ThemeToggle from '@/components/common/ThemeToggle.vue'
import SearchModal from '@/components/common/SearchModal.vue'
import UserMenu from '@/components/common/UserMenu.vue'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const authStore = useAuthStore()
const searchOpen = ref(false)

function openSearch(): void {
  searchOpen.value = true
}

defineExpose({
  openSearch,
})

const navLinks = [
  { label: '发现广场', to: '/', activeMatch: 'plaza-home' },
  { label: '阅读演示', to: '/@zhige/design-guide/overview', activeMatch: 'reader-doc' },
  { label: '个人工作台', to: '/workspace', activeMatch: 'workspace-home' },
]

function isActive(name: string): boolean {
  if (name === 'reader-doc') {
    return route.name === 'reader-doc' || route.name === 'reader-book'
  }
  return route.name === name
}
</script>

<template>
  <div class="min-h-screen flex flex-col bg-canvas text-ink-primary">
    <header class="zg-glass-header sticky top-0 z-40">
      <div class="mx-auto flex h-full max-w-[1280px] items-center justify-between gap-4 px-4 sm:px-6">
        <div class="flex items-center gap-6">
          <RouterLink to="/" class="inline-flex items-center shrink-0">
            <BrandMark :size="24" show-label />
          </RouterLink>

          <nav class="hidden md:flex items-center gap-1" aria-label="主导航">
            <RouterLink
              v-for="item in navLinks"
              :key="item.to"
              :to="item.to"
              class="rounded-control px-3 py-1.5 text-[13.5px] font-medium transition-colors"
              :class="
                isActive(item.activeMatch)
                  ? 'bg-accent-soft text-accent-text'
                  : 'text-ink-secondary hover:bg-[var(--zg-bg-hover)] hover:text-ink-primary'
              "
            >
              {{ item.label }}
            </RouterLink>
          </nav>
        </div>

        <div class="flex items-center gap-2 sm:gap-2.5">
          <button
            type="button"
            class="inline-flex h-[34px] items-center gap-2 rounded-control border border-line bg-subtle px-2.5 sm:px-3 text-[13px] text-ink-muted transition-colors hover:border-line-strong hover:text-ink-primary cursor-pointer"
            @click="searchOpen = true"
          >
            <Search :size="14" class="shrink-0" />
            <span class="hidden sm:inline pr-3">搜索知识库...</span>
            <kbd
              class="hidden sm:inline-flex items-center rounded border border-line bg-elevated px-1.5 py-0.5 font-mono text-[10.5px] text-ink-faint leading-none"
            >
              Ctrl K
            </kbd>
          </button>

          <ThemeToggle />

          <div class="hidden sm:block h-4 w-px bg-line mx-0.5" />

          <UserMenu v-if="authStore.isAuthenticated" />
          <template v-else>
            <RouterLink
              to="/login"
              class="inline-flex h-[34px] items-center rounded-control px-3 text-[13.5px] font-medium text-ink-secondary transition-colors hover:bg-[var(--zg-bg-hover)] hover:text-ink-primary"
            >
              登录
            </RouterLink>
            <RouterLink
              to="/register"
              class="inline-flex h-[34px] items-center rounded-control bg-accent px-3.5 text-[13.5px] font-medium text-[var(--zg-text-on-accent)] transition-colors hover:bg-accent-hover"
            >
              注册
            </RouterLink>
          </template>
        </div>
      </div>
    </header>

    <main class="flex-1">
      <slot :open-search="openSearch" />
    </main>

    <footer class="border-t border-line bg-subtle/60">
      <div
        class="mx-auto flex max-w-[1280px] flex-col gap-3 px-4 py-6 text-[12.5px] text-ink-muted sm:flex-row sm:items-center sm:justify-between sm:px-6"
      >
        <div class="flex items-center gap-2">
          <BrandMark :size="18" />
          <span>知阁（ZhiGe）· 统一美学多租户云端知识库平台</span>
        </div>
        <div class="flex items-center gap-4">
          <RouterLink to="/@zhige/design-guide/overview" class="hover:text-ink-primary transition-colors">
            阅读端规范
          </RouterLink>
          <RouterLink to="/workspace" class="hover:text-ink-primary transition-colors">
            工作台
          </RouterLink>
          <RouterLink v-if="authStore.isAdmin" to="/admin" class="hover:text-ink-primary transition-colors">
            治理后台
          </RouterLink>
        </div>
      </div>
    </footer>

    <SearchModal v-model:open="searchOpen" scope-label="发现广场" />
  </div>
</template>
