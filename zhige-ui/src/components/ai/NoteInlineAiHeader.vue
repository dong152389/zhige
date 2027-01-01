<script setup lang="ts">
/**
 * 文章顶部轻量 AI 导读条与原地流式摘要组件。
 * 静息态保持单行极简发丝线工具条，不破坏正文阅读呼吸感；
 * 点击「生成摘要」后原地平滑展开流式导读摘要，并支持一键将当前摘要会话无缝移交至右侧并排分栏继续追问。
 */
import { computed } from 'vue'
import {
  ArrowRight,
  ChevronUp,
  FileText,
  GitBranch,
  Loader2,
  PanelRight,
  RefreshCw,
  Sparkles,
  Square,
} from 'lucide-vue-next'
import AiMarkdownMessage from '@/components/ai/AiMarkdownMessage.vue'
import { useAiStore } from '@/stores/ai'
import type { AiCurrentDoc } from '@/types/ai'

const props = defineProps<{
  /** 当前阅读中的文章上下文 */
  doc: AiCurrentDoc
}>()

const aiStore = useAiStore()

/** 当前文章对应的内联 AI 摘要运行态 */
const summaryState = computed(() => aiStore.getInlineSummary(props.doc.id))

/** 当前文章是否已经生成了可读摘要内容 */
const hasSummaryContent = computed(() => Boolean(summaryState.value?.content.trim()))

/** 是否处于展开显示摘要卡片态 */
const isExpanded = computed(() => Boolean(summaryState.value?.expanded))

/** 是否正在流式生成本文摘要 */
const isStreaming = computed(() => Boolean(summaryState.value?.streaming))

/** 点击「生成摘要 / 展开摘要 / 收起摘要」主按钮 */
function handleToggleSummary(): void {
  if (!summaryState.value) {
    void aiStore.generateInlineSummary(props.doc, false)
    return
  }
  if (summaryState.value.expanded) {
    aiStore.setInlineSummaryExpanded(props.doc.id, false)
    return
  }
  if (hasSummaryContent.value || summaryState.value.streaming) {
    aiStore.setInlineSummaryExpanded(props.doc.id, true)
    return
  }
  void aiStore.generateInlineSummary(props.doc, true)
}

/** 强制重新生成本文顶部摘要 */
function handleRegenerate(): void {
  void aiStore.generateInlineSummary(props.doc, true)
}

/** 在右侧并排停靠分栏中梳理本文结构与知识脉络 */
function handleOutlineBreakdown(): void {
  void aiStore.triggerContextualAsk({
    scope: 'DOC',
    mode: 'docked',
    autoSend: true,
    prompt: `请为《${props.doc.title}》梳理清晰的知识结构、核心概念与学习重点。`,
  })
}

/** 将原地摘要会话直接移交至右侧并排停靠分栏继续追问 */
function handleContinueInSidebar(): void {
  void aiStore.continueSummaryInSidebar(props.doc.id)
}

/** 切换右侧并排停靠 AI 分栏 */
function handleToggleDock(): void {
  if (aiStore.isDockedOpen) {
    aiStore.setViewMode('closed')
  } else {
    aiStore.setViewMode('docked')
  }
}
</script>

<template>
  <section class="ni-ai-header" aria-label="AI 阅读辅助">
    <!-- 静息态极简单行导读条 -->
    <div class="ni-strip">
      <div class="flex min-w-0 flex-wrap items-center gap-1.5 sm:gap-2">
        <span class="ni-label">
          <Sparkles :size="13" :stroke-width="1.9" class="ni-label-icon" />
          <span>AI 导读</span>
        </span>

        <button
          type="button"
          class="ni-chip"
          :class="{ 'is-active': isExpanded }"
          @click="handleToggleSummary"
        >
          <Loader2 v-if="isStreaming" :size="12.5" class="animate-spin text-accent-text" />
          <FileText v-else :size="12.5" />
          <span>
            {{
              isStreaming
                ? '正在提炼摘要…'
                : isExpanded
                  ? '收起摘要'
                  : hasSummaryContent
                    ? '查看摘要'
                    : '生成摘要'
            }}
          </span>
        </button>

        <button
          type="button"
          class="ni-chip"
          @click="handleOutlineBreakdown"
        >
          <GitBranch :size="12.5" />
          <span>梳理结构</span>
        </button>
      </div>

      <button
        type="button"
        class="ni-dock-btn"
        :class="{ 'is-open': aiStore.isDockedOpen }"
        :title="aiStore.isDockedOpen ? '收起右侧并排问答分栏' : '在右侧展开并排问答分栏 (Ctrl+I)'"
        @click="handleToggleDock"
      >
        <PanelRight :size="13" />
        <span>{{ aiStore.isDockedOpen ? '收起分栏' : '侧栏问答' }}</span>
      </button>
    </div>

    <!-- 原地流式展开的精简摘要面板 -->
    <Transition name="ni-unfold">
      <div v-if="isExpanded && summaryState" class="ni-summary-card">
        <div class="ni-summary-head">
          <div class="flex items-center gap-1.5 text-[12px] font-medium text-ink-secondary">
            <Loader2 v-if="isStreaming" :size="12.5" class="animate-spin text-accent-text" />
            <Sparkles v-else :size="12.5" class="text-accent-text" />
            <span>{{ isStreaming ? '正在生成本文导读摘要…' : '本文 AI 导读摘要' }}</span>
          </div>

          <div class="flex items-center gap-1">
            <button
              v-if="isStreaming"
              type="button"
              class="ni-summary-action is-danger"
              @click="aiStore.stopInlineSummary(doc.id)"
            >
              <Square :size="10.5" fill="currentColor" />
              <span>停止</span>
            </button>

            <template v-else>
              <button
                type="button"
                class="ni-summary-action"
                title="重新生成摘要"
                @click="handleRegenerate"
              >
                <RefreshCw :size="11.5" />
                <span class="hidden sm:inline">重生成</span>
              </button>

              <button
                type="button"
                class="ni-summary-action is-accent"
                title="带着本篇摘要上下文在右侧分栏继续追问"
                @click="handleContinueInSidebar"
              >
                <span>在右侧继续追问</span>
                <ArrowRight :size="12" />
              </button>
            </template>

            <button
              type="button"
              class="ni-summary-icon-btn"
              title="收起摘要"
              aria-label="收起本文摘要"
              @click="aiStore.setInlineSummaryExpanded(doc.id, false)"
            >
              <ChevronUp :size="14" />
            </button>
          </div>
        </div>

        <div class="ni-summary-body">
          <p v-if="summaryState.error" class="text-[12.5px] text-[var(--zg-callout-danger-title)]">
            {{ summaryState.error }}
          </p>
          <AiMarkdownMessage
            v-else-if="summaryState.content"
            :content="summaryState.content"
            :streaming="isStreaming"
          />
          <div v-else class="flex items-center gap-2 py-1 text-[12.5px] text-ink-muted">
            <Loader2 :size="13" class="animate-spin text-accent-text" />
            <span>正在通读正文并提炼要点…</span>
          </div>
        </div>
      </div>
    </Transition>
  </section>
</template>

<style scoped>
.ni-ai-header {
  margin-top: -14px;
  margin-bottom: 26px;
}

.ni-strip {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 9px 0;
  border-bottom: 1px solid var(--zg-border-subtle);
}

.ni-label {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-right: 4px;
  font-size: 12px;
  font-weight: 560;
  color: var(--zg-text-muted);
  white-space: nowrap;
}

.ni-label-icon {
  color: var(--zg-accent-text);
}

.ni-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 27px;
  padding: 0 10px;
  border-radius: 7px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-secondary);
  font-size: 12px;
  font-weight: 520;
  cursor: pointer;
  transition:
    border-color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.ni-chip:hover {
  border-color: var(--zg-border-strong);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-primary);
}

.ni-chip.is-active {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.ni-dock-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 27px;
  padding: 0 9px;
  border-radius: 7px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--zg-text-muted);
  font-size: 12px;
  font-weight: 520;
  cursor: pointer;
  transition:
    background-color 140ms var(--zg-ease),
    border-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.ni-dock-btn:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.ni-dock-btn.is-open {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

/* 原地展开的摘要面板：克制的编辑感左侧强调线 */
.ni-summary-card {
  margin-top: 12px;
  border-radius: 10px;
  border: 1px solid var(--zg-border-default);
  border-left: 2.5px solid var(--zg-accent);
  background-color: var(--zg-bg-subtle);
  overflow: hidden;
}

.ni-summary-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 12px;
  border-bottom: 1px solid var(--zg-border-subtle);
}

.ni-summary-action {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 24px;
  padding: 0 8px;
  border-radius: 6px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--zg-text-muted);
  font-size: 11.5px;
  font-weight: 540;
  cursor: pointer;
  transition:
    background-color 130ms var(--zg-ease),
    border-color 130ms var(--zg-ease),
    color 130ms var(--zg-ease);
}

.ni-summary-action:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.ni-summary-action.is-accent {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.ni-summary-action.is-accent:hover {
  background-color: var(--zg-accent-soft-hover);
}

.ni-summary-action.is-danger {
  color: var(--zg-status-err);
}

.ni-summary-action.is-danger:hover {
  background-color: var(--zg-status-err-bg);
}

.ni-summary-icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 6px;
  border: 0;
  background: transparent;
  color: var(--zg-text-faint);
  cursor: pointer;
}

.ni-summary-icon-btn:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.ni-summary-body {
  padding: 12px 14px;
  font-size: 13.25px;
}

.ni-unfold-enter-active,
.ni-unfold-leave-active {
  transition: opacity 160ms var(--zg-ease), transform 160ms var(--zg-ease);
}

.ni-unfold-enter-from,
.ni-unfold-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}
</style>
