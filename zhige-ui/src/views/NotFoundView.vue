<script setup lang="ts">
/**
 * 404 未找到页面视图组件。
 * 提示页面不存在或属于站长私密内容，并提供返回首页与浏览笔记入口。
 */
import { ArrowLeft, Compass } from 'lucide-vue-next'
import SiteLayout from '@/layouts/SiteLayout.vue'
</script>

<template>
  <SiteLayout>
    <div class="mx-auto flex max-w-[540px] flex-col items-center px-4 py-24 text-center">
      <span class="inline-flex h-12 w-12 items-center justify-center rounded-card border border-accent-border bg-accent-soft text-accent-text">
        <Compass :size="22" />
      </span>
      <p class="mt-5 font-mono text-[13px] font-semibold text-accent-text">404</p>
      <h1 class="mt-1.5 text-[22px] font-semibold tracking-tight text-ink-primary">未找到该页面</h1>
      <p class="mt-2 text-[14px] leading-[1.65] text-ink-muted">
        你访问的链接可能已移动、被删除，或属于站长私密笔记。
      </p>
      <div class="mt-7 flex items-center gap-3">
        <RouterLink
          to="/"
          class="inline-flex h-9 items-center gap-1.5 rounded-control bg-accent px-4 text-[13.5px] font-medium text-[var(--zg-text-on-accent)] transition-colors hover:bg-accent-hover"
        >
          <ArrowLeft :size="14" />
          返回首页
        </RouterLink>
        <RouterLink
          to="/notes"
          class="inline-flex h-9 items-center rounded-control border border-line px-4 text-[13.5px] font-medium text-ink-secondary transition-colors hover:border-line-strong hover:text-ink-primary"
        >
          浏览全部笔记
        </RouterLink>
      </div>
    </div>
  </SiteLayout>
</template>
