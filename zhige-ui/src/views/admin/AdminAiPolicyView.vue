<script setup lang="ts">
/**
 * 管理后台「策略与限流」独立一级视图（`/admin/ai-policy`）。
 * 采用与站点设置页一致的居中容器布局，集中管理 AI 问答开关、附加系统提示词、
 * RAG 检索推理参数以及提问频次与向量 RPM 限流策略。
 */
import { SlidersHorizontal } from 'lucide-vue-next'
import AdminLayout from '@/layouts/AdminLayout.vue'
import AiSettingsTab from '@/components/admin/ai/AiSettingsTab.vue'
</script>

<template>
  <AdminLayout>
    <div class="mx-auto max-w-[820px] px-4 py-8 sm:px-6 sm:py-10">
      <div class="mb-7">
        <div class="flex items-center gap-2.5">
          <span class="inline-flex h-8 w-8 items-center justify-center rounded-lg border border-accent-border bg-accent-soft text-accent-text">
            <SlidersHorizontal :size="16" />
          </span>
          <h1 class="text-[22px] font-bold tracking-tight text-ink-primary">策略与限流</h1>
        </div>
        <p class="mt-1.5 text-[13.5px] text-ink-muted">
          管理 AI 问答功能开关、系统提示词约束、知识库检索推理参数与请求频次限流规则。
        </p>
      </div>

      <AiSettingsTab />
    </div>
  </AdminLayout>
</template>
