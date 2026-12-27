<script setup lang="ts">
import { ArrowLeft, BookCheck, Settings, ShieldCheck, Users } from 'lucide-vue-next'
import BrandMark from '@/components/common/BrandMark.vue'
import ThemeToggle from '@/components/common/ThemeToggle.vue'
import UserMenu from '@/components/common/UserMenu.vue'
import { useAuthStore } from '@/stores/auth'

export type AdminSection = 'users' | 'config' | 'books'

defineProps<{
  activeSection: AdminSection
}>()

const emit = defineEmits<{
  'update:activeSection': [section: AdminSection]
}>()

const authStore = useAuthStore()

const sections: Array<{ id: AdminSection; label: string; icon: typeof Users }> = [
  { id: 'users', label: '用户管理', icon: Users },
  { id: 'config', label: '系统配置', icon: Settings },
  { id: 'books', label: '知识库治理', icon: BookCheck },
]
</script>

<template>
  <div class="min-h-screen flex flex-col bg-canvas text-ink-primary">
    <header class="zg-glass-header sticky top-0 z-30">
      <div class="mx-auto flex h-full max-w-[1280px] items-center justify-between px-4 sm:px-6">
        <div class="flex items-center gap-3">
          <RouterLink to="/" class="inline-flex items-center">
            <BrandMark :size="22" show-label />
          </RouterLink>
          <span class="h-4 w-px bg-line" aria-hidden="true" />
          <span class="inline-flex items-center gap-1.5 rounded-full bg-accent-soft px-2.5 py-0.5 text-[11.5px] font-medium text-accent-text">
            <ShieldCheck :size="13" />
            平台治理
          </span>
        </div>

        <div class="flex items-center gap-2">
          <ThemeToggle />
          <RouterLink
            to="/"
            class="inline-flex h-[34px] items-center gap-1.5 rounded-control border border-line px-3 text-[13px] font-medium text-ink-secondary hover:border-line-strong hover:text-ink-primary transition-colors"
          >
            <ArrowLeft :size="14" />
            返回广场
          </RouterLink>
          <UserMenu v-if="authStore.isAuthenticated" />
        </div>
      </div>
    </header>

    <div class="mx-auto flex w-full max-w-[1280px] flex-1 flex-col gap-6 px-4 py-6 sm:px-6 lg:flex-row lg:py-8">
      <nav class="flex flex-row gap-1 overflow-x-auto lg:w-[208px] lg:shrink-0 lg:flex-col" aria-label="治理菜单">
        <button
          v-for="item in sections"
          :key="item.id"
          type="button"
          class="flex shrink-0 items-center gap-2.5 rounded-control px-3 py-2 text-[13.5px] font-medium transition-colors cursor-pointer text-left"
          :class="
            activeSection === item.id
              ? 'bg-accent-soft text-accent-text'
              : 'text-ink-secondary hover:bg-[var(--zg-bg-hover)] hover:text-ink-primary'
          "
          @click="emit('update:activeSection', item.id)"
        >
          <component :is="item.icon" :size="16" :stroke-width="1.85" />
          <span>{{ item.label }}</span>
        </button>
      </nav>

      <main class="min-w-0 flex-1">
        <slot />
      </main>
    </div>
  </div>
</template>
