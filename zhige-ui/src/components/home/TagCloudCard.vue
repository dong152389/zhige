<script setup lang="ts">
import { computed } from 'vue'
import { Tag, X } from 'lucide-vue-next'
import type { TaxonomyCount } from '@/types/site'
import { isTaxonomyEqual } from '@/utils/taxonomy'

type TagTier = 1 | 2 | 3 | 4

const props = withDefaults(
  defineProps<{
    tags: TaxonomyCount[]
    activeTag: string
    loading?: boolean
  }>(),
  {
    loading: false,
  },
)

const emit = defineEmits<{
  (e: 'select', tag: string): void
}>()

const countRange = computed(() => {
  if (props.tags.length === 0) {
    return { min: 0, max: 0 }
  }
  let min = Number.POSITIVE_INFINITY
  let max = Number.NEGATIVE_INFINITY
  for (const item of props.tags) {
    if (item.count < min) min = item.count
    if (item.count > max) max = item.count
  }
  return { min, max }
})

function resolveTier(count: number): TagTier {
  const { min, max } = countRange.value
  if (max <= min) {
    // 全部频次相同时维持平衡的中高视觉权重
    return max >= 2 ? 3 : 2
  }
  const ratio = (count - min) / (max - min)
  if (ratio >= 0.72) return 4
  if (ratio >= 0.44) return 3
  if (ratio >= 0.18) return 2
  return 1
}

const decoratedTags = computed(() =>
  props.tags.map((item) => ({
    name: item.name,
    count: item.count,
    tier: resolveTier(item.count),
    active: isTaxonomyEqual(item.name, props.activeTag),
  })),
)

function handleClick(name: string, active: boolean): void {
  emit('select', active ? '' : name)
}
</script>

<template>
  <section class="tc-card" aria-label="高频标签">
    <header class="tc-header">
      <div class="flex min-w-0 items-center gap-2">
        <Tag :size="14" :stroke-width="2" class="shrink-0 text-accent-text" />
        <h2 class="text-[13.5px] font-semibold tracking-[-0.015em] text-ink-primary">高频标签</h2>
      </div>

      <div class="flex shrink-0 items-center gap-2">
        <button
          v-if="activeTag"
          type="button"
          class="tc-reset-btn"
          title="清除标签筛选"
          @click="emit('select', '')"
        >
          <X :size="11" />
          清除
        </button>
        <span
          v-if="tags.length > 0"
          class="zg-tabular rounded-full bg-muted px-2 py-0.5 font-mono text-[11px] font-medium text-ink-muted"
        >
          {{ tags.length }}
        </span>
      </div>
    </header>

    <div class="tc-body">
      <!-- 首次加载骨架 -->
      <div v-if="loading && tags.length === 0" class="flex flex-wrap gap-2">
        <span
          v-for="w in [62, 82, 54, 74, 90, 58, 68]"
          :key="w"
          class="h-7 rounded-full bg-muted animate-pulse"
          :style="{ width: `${w}px` }"
        />
      </div>

      <!-- 标签云主体 -->
      <div v-else-if="decoratedTags.length > 0" class="flex flex-wrap items-center gap-2">
        <button
          v-for="item in decoratedTags"
          :key="item.name"
          type="button"
          class="tc-pill"
          :class="[`is-tier-${item.tier}`, { 'is-active': item.active }]"
          :aria-pressed="item.active"
          :title="`标签：${item.name}（${item.count} 篇）`"
          @click="handleClick(item.name, item.active)"
        >
          <span class="tc-hash">#</span>
          <span class="tc-name">{{ item.name }}</span>
          <span class="tc-count zg-tabular">{{ item.count }}</span>
        </button>
      </div>

      <!-- 空状态 -->
      <div v-else class="tc-empty">
        <Tag :size="16" class="text-ink-faint opacity-75" />
        <span>暂无标签</span>
      </div>
    </div>
  </section>
</template>

<style scoped>
.tc-card {
  border-radius: 16px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-card), var(--zg-specular-top);
  overflow: hidden;
  transition: var(--zg-theme-transition);
}

.tc-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 15px 18px 8px;
}

.tc-reset-btn {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  height: 22px;
  padding: 0 7.5px;
  border-radius: 999px;
  border: 1px solid var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-size: 11px;
  font-weight: 560;
  cursor: pointer;
  transition: background-color 140ms var(--zg-ease), border-color 140ms var(--zg-ease);
}

.tc-reset-btn:hover {
  border-color: var(--zg-accent);
  background-color: var(--zg-accent-soft-hover);
}

.tc-body {
  padding: 6px 18px 18px;
}

.tc-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: 100%;
  border-radius: 999px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-secondary);
  line-height: 1.25;
  cursor: pointer;
  transition:
    transform 160ms var(--zg-ease),
    border-color 160ms var(--zg-ease),
    background-color 160ms var(--zg-ease),
    color 160ms var(--zg-ease),
    box-shadow 160ms var(--zg-ease);
}

.tc-pill:hover {
  transform: translateY(-1px);
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  box-shadow: var(--zg-shadow-soft);
}

.tc-pill:focus-visible {
  outline: 2px solid var(--zg-accent);
  outline-offset: 2px;
}

.tc-pill.is-tier-4 {
  padding: 5.5px 11.5px;
  font-size: 14.5px;
  font-weight: 640;
  letter-spacing: -0.015em;
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  box-shadow: var(--zg-specular-top);
}

.tc-pill.is-tier-3 {
  padding: 4.5px 10.5px;
  font-size: 13px;
  font-weight: 560;
  border-color: var(--zg-border-default);
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-primary);
}

.tc-pill.is-tier-2 {
  padding: 3.5px 9px;
  font-size: 12.25px;
  font-weight: 450;
  border-color: var(--zg-border-subtle);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-secondary);
}

.tc-pill.is-tier-1 {
  padding: 3px 8.5px;
  font-size: 11.75px;
  font-weight: 400;
  border-color: var(--zg-border-subtle);
  background-color: transparent;
  color: var(--zg-text-muted);
}

.tc-pill.is-active {
  border-color: var(--zg-accent);
  background-color: var(--zg-accent);
  color: var(--zg-text-on-accent);
  box-shadow: 0 2px 10px -4px rgba(13, 148, 136, 0.48);
}

.tc-pill.is-active:hover {
  border-color: var(--zg-accent-hover);
  background-color: var(--zg-accent-hover);
  color: var(--zg-text-on-accent);
}

.tc-hash {
  opacity: 0.58;
  font-weight: 500;
  flex-shrink: 0;
}

.tc-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tc-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 17px;
  height: 17px;
  padding: 0 4.5px;
  margin-left: 1px;
  border-radius: 999px;
  background-color: var(--zg-bg-muted);
  font-family: var(--zg-font-mono);
  font-size: 10px;
  font-weight: 550;
  font-variant-numeric: tabular-nums;
  line-height: 1;
  color: var(--zg-text-faint);
  flex-shrink: 0;
  transition: background-color 150ms var(--zg-ease), color 150ms var(--zg-ease);
}

.tc-pill.is-tier-4 .tc-count {
  background-color: var(--zg-accent-soft-hover);
  color: var(--zg-accent-text);
}

.tc-pill.is-tier-3 .tc-count {
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-muted);
}

.tc-pill:hover .tc-count {
  background-color: var(--zg-accent-soft-hover);
  color: var(--zg-accent-text);
}

.tc-pill.is-active .tc-count {
  background-color: rgba(255, 255, 255, 0.24);
  color: var(--zg-text-on-accent);
}

.dark .tc-pill.is-active .tc-count {
  background-color: rgba(4, 47, 46, 0.24);
  color: var(--zg-text-on-accent);
}

.tc-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 18px 8px;
  font-size: 12.5px;
  color: var(--zg-text-faint);
}
</style>