<script setup lang="ts">
/**
 * 文章底部轻量 AI 追问条组件。
 * 位于正文结尾与上下篇导航之间，提供上下文快捷追问胶囊与单行直接输入框；
 * 提交后自动在右侧并排停靠分栏展开并流式回答，消除读完文章后去寻觅悬浮按钮的割裂感。
 */
import { ref } from 'vue'
import { ArrowUp, Library, Sparkles } from 'lucide-vue-next'
import { useAiStore } from '@/stores/ai'
import type { AiCurrentDoc, AiScopeType } from '@/types/ai'

const props = defineProps<{
  /** 当前阅读中的文章上下文 */
  doc: AiCurrentDoc
}>()

const aiStore = useAiStore()
const questionInput = ref('')

/** 底部快捷追问建议项定义 */
interface QuickFollowUpItem {
  /** 胶囊展示文案 */
  label: string
  /** 发送给 AI 的完整提问文本 */
  prompt: string
  /** 问答范围（本文 / 全库） */
  scope: AiScopeType
}

/** 结合当前文章的 3 个高频收尾追问建议 */
const quickItems: QuickFollowUpItem[] = [
  {
    label: '提炼核心要点',
    prompt: '请帮我提炼这篇文章最值得记住的 3~5 个核心要点。',
    scope: 'DOC',
  },
  {
    label: '举个实战例子',
    prompt: '请结合本文讲解的核心知识点，给出一个贴近真实工程场景的实战例子。',
    scope: 'DOC',
  },
  {
    label: '关联知识库其他笔记',
    prompt: '',
    scope: 'ALL',
  },
]

/**
 * 提交自定义追问并在右侧并排停靠分栏展开流式回答。
 */
function handleSubmit(): void {
  const text = questionInput.value.trim()
  if (!text) return
  questionInput.value = ''
  void aiStore.triggerContextualAsk({
    scope: 'DOC',
    mode: 'docked',
    autoSend: true,
    prompt: text,
  })
}

/**
 * 点击快捷追问胶囊，按其作用域在右侧并排停靠分栏发起问答。
 *
 * @param item 被点击的快捷追问项
 */
function handleQuickAsk(item: QuickFollowUpItem): void {
  const prompt =
    item.scope === 'ALL'
      ? `知识库中还有哪些笔记与《${props.doc.title}》的主题高度相关？请列出它们之间的联系与差异。`
      : item.prompt
  void aiStore.triggerContextualAsk({
    scope: item.scope,
    mode: 'docked',
    autoSend: true,
    prompt,
  })
}

/**
 * 输入框按回车直接提交追问。
 *
 * @param event 原生键盘事件
 */
function handleKeydown(event: KeyboardEvent): void {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault()
    handleSubmit()
  }
}
</script>

<template>
  <section class="ni-footer-ask" aria-label="基于本文继续追问 AI">
    <div class="ni-footer-top">
      <div class="flex min-w-0 items-center gap-1.5 text-[12.5px] font-medium text-ink-secondary">
        <Sparkles :size="13.5" class="shrink-0 text-accent-text" />
        <span class="truncate">读完有疑问？基于《{{ doc.title }}》继续追问</span>
      </div>

      <div class="flex flex-wrap items-center gap-1.5">
        <button
          v-for="item in quickItems"
          :key="item.label"
          type="button"
          class="ni-footer-chip"
          @click="handleQuickAsk(item)"
        >
          <Library v-if="item.scope === 'ALL'" :size="11.5" class="text-ink-faint" />
          <span>{{ item.label }}</span>
        </button>
      </div>
    </div>

    <div class="ni-footer-input-box">
      <input
        v-model="questionInput"
        type="text"
        maxlength="600"
        class="ni-footer-input"
        placeholder="输入你想进一步了解的细节，回车在右侧并排分栏展开回答…"
        @keydown="handleKeydown"
      />
      <button
        type="button"
        class="ni-footer-send"
        :disabled="!questionInput.trim()"
        title="在右侧并排分栏提问 (Enter)"
        aria-label="发送追问"
        @click="handleSubmit"
      >
        <ArrowUp :size="14" :stroke-width="2.2" />
      </button>
    </div>
  </section>
</template>

<style scoped>
.ni-footer-ask {
  margin-top: 44px;
  padding: 14px 16px;
  border-radius: 12px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  display: flex;
  flex-direction: column;
  gap: 11px;
}

.ni-footer-top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px 12px;
}

.ni-footer-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 25px;
  padding: 0 9px;
  border-radius: 999px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-secondary);
  font-size: 11.5px;
  font-weight: 500;
  cursor: pointer;
  transition:
    border-color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.ni-footer-chip:hover {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.ni-footer-input-box {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 5px 4px 12px;
  border-radius: 10px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  transition:
    border-color 150ms var(--zg-ease),
    box-shadow 150ms var(--zg-ease);
}

.ni-footer-input-box:focus-within {
  border-color: var(--zg-border-strong);
  box-shadow: 0 0 0 3px var(--zg-accent-soft);
}

.ni-footer-input {
  flex: 1;
  min-width: 0;
  height: 32px;
  border: 0;
  background: transparent;
  color: var(--zg-text-primary);
  font-size: 13px;
  outline: none;
}

.ni-footer-input::placeholder {
  color: var(--zg-text-faint);
}

.ni-footer-send {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 8px;
  border: 0;
  background-color: var(--zg-accent);
  color: var(--zg-text-on-accent);
  cursor: pointer;
  flex-shrink: 0;
  transition:
    background-color 140ms var(--zg-ease),
    opacity 140ms var(--zg-ease);
}

.ni-footer-send:hover:not(:disabled) {
  background-color: var(--zg-accent-hover);
}

.ni-footer-send:disabled {
  opacity: 0.3;
  cursor: not-allowed;
}
</style>
