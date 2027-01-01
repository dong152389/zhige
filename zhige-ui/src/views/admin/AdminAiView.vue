<script setup lang="ts">
/**
 * 管理后台「AI 与知识库」一级工作台视图（`/admin/ai`）。
 * 使用 Naive UI 标签页统一聚合模型配置、知识库索引、用量统计与策略限流四大模块。
 */
import { ref } from 'vue'
import { NTabPane, NTabs } from 'naive-ui'
import { BarChart3, Cpu, Database, SlidersHorizontal, Sparkles } from 'lucide-vue-next'
import AdminLayout from '@/layouts/AdminLayout.vue'
import AiIndexTab from '@/components/admin/ai/AiIndexTab.vue'
import AiModelsTab from '@/components/admin/ai/AiModelsTab.vue'
import AiSettingsTab from '@/components/admin/ai/AiSettingsTab.vue'
import AiUsageTab from '@/components/admin/ai/AiUsageTab.vue'

/** 当前激活的 AI 后台子标签页键值 */
type AiAdminTabKey = 'models' | 'index' | 'usage' | 'settings'

const activeTab = ref<AiAdminTabKey>('models')
</script>

<template>
  <AdminLayout>
    <div class="mx-auto max-w-[1160px] px-4 py-7 sm:px-6 sm:py-9">
      <!-- 页面头部 -->
      <div class="mb-6 flex flex-wrap items-start justify-between gap-3">
        <div>
          <div class="flex items-center gap-2.5">
            <span class="inline-flex h-8 w-8 items-center justify-center rounded-lg border border-accent-border bg-accent-soft text-accent-text">
              <Sparkles :size="16" />
            </span>
            <h1 class="text-[22px] font-bold tracking-tight text-ink-primary">AI 与知识库</h1>
          </div>
          <p class="mt-1.5 text-[13.5px] text-ink-muted">
            统一管理对话 / 向量 / 重排模型接口、PostgreSQL 向量索引、Token 用量报表与问答限流策略。
          </p>
        </div>
      </div>

      <!-- 四大功能标签页 -->
      <NTabs v-model:value="activeTab" type="line" animated>
        <NTabPane name="models">
          <template #tab>
            <span class="inline-flex items-center gap-1.5">
              <Cpu :size="14" />
              <span>渠道与模型</span>
            </span>
          </template>
          <div class="pt-3">
            <AiModelsTab />
          </div>
        </NTabPane>

        <NTabPane name="index">
          <template #tab>
            <span class="inline-flex items-center gap-1.5">
              <Database :size="14" />
              <span>知识库索引</span>
            </span>
          </template>
          <div class="pt-3">
            <AiIndexTab />
          </div>
        </NTabPane>

        <NTabPane name="usage">
          <template #tab>
            <span class="inline-flex items-center gap-1.5">
              <BarChart3 :size="14" />
              <span>用量统计</span>
            </span>
          </template>
          <div class="pt-3">
            <AiUsageTab />
          </div>
        </NTabPane>

        <NTabPane name="settings">
          <template #tab>
            <span class="inline-flex items-center gap-1.5">
              <SlidersHorizontal :size="14" />
              <span>策略与限流</span>
            </span>
          </template>
          <div class="pt-3">
            <AiSettingsTab />
          </div>
        </NTabPane>
      </NTabs>
    </div>
  </AdminLayout>
</template>
