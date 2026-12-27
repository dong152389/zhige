<script setup lang="ts">
import { ArrowLeft, Compass } from 'lucide-vue-next'
import PlazaLayout from '@/layouts/PlazaLayout.vue'
</script>

<template>
  <PlazaLayout>
    <div class="mx-auto flex max-w-[560px] flex-col items-center px-4 py-24 text-center">
      <span class="inline-flex h-12 w-12 items-center justify-center rounded-card bg-accent-soft text-accent-text border border-accent-border">
        <Compass :size="22" />
      </span>
      <p class="mt-5 font-mono text-[13px] font-semibold text-accent-text">404</p>
      <h1 class="mt-1.5 text-[22px] font-semibold tracking-tight text-ink-primary">未找到该页面</h1>
      <p class="mt-2 text-[14px] leading-[1.65] text-ink-muted">
        你访问的链接可能已移动、被删除，或属于私有知识库。
      </p>
      <div class="mt-7 flex items-center gap-3">
        <RouterLink
          to="/"
          class="inline-flex h-9 items-center gap-1.5 rounded-control bg-accent px-4 text-[13.5px] font-medium text-[var(--zg-text-on-accent)] hover:bg-accent-hover transition-colors"
        >
          <ArrowLeft :size="14" />
          返回发现广场
        </RouterLink>
        <RouterLink
          to="/@zhige/design-guide/overview"
          class="inline-flex h-9 items-center rounded-control border border-line px-4 text-[13.5px] font-medium text-ink-secondary hover:border-line-strong hover:text-ink-primary transition-colors"
        >
          查看阅读演示
        </RouterLink>
      </div>
    </div>
  </PlazaLayout>
</template>
