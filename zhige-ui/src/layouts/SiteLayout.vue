<script setup lang="ts">
import { ref } from 'vue'
import SearchModal from '@/components/common/SearchModal.vue'
import SiteHeader from '@/components/common/SiteHeader.vue'
import { useSiteStore } from '@/stores/site'

const siteStore = useSiteStore()
const searchOpen = ref(false)
</script>

<template>
  <div class="min-h-screen flex flex-col bg-canvas text-ink-primary">
    <SiteHeader @open-search="searchOpen = true" />

    <main class="flex-1">
      <slot :open-search="() => (searchOpen = true)" />
    </main>

    <footer class="border-t border-line-subtle bg-canvas">
      <div class="mx-auto flex max-w-[1200px] flex-col items-center justify-between gap-2 px-4 py-6 text-[12.5px] text-ink-faint sm:flex-row sm:px-6">
        <p>{{ siteStore.site.title }} · 个人笔记与技术博客</p>
        <div class="flex items-center gap-4">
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
