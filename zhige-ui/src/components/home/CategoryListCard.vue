<script setup lang="ts">
/**
 * 首页右侧文章分类导航卡片组件。
 * 展示全部文章入口及各分类文章数量，支持点击切换或再次点击取消分类筛选。
 */
import { Layers } from 'lucide-vue-next'
import type { TaxonomyCount } from '@/types/site'
import { getHueStyle } from '@/utils/palette'
import { isTaxonomyEqual } from '@/utils/taxonomy'

withDefaults(
  defineProps<{
    categories: TaxonomyCount[]
    activeCategory: string
    totalCount: number
    loading?: boolean
  }>(),
  {
    loading: false,
  },
)

const emit = defineEmits<{
  (e: 'select', category: string): void
}>()

/**
 * 切换分类选中状态；若点击当前已激活分类则向外发出空串以取消筛选。
 *
 * @param name 被点击的分类名称
 * @param active 当前分类是否处于激活状态
 */
function handleSelect(name: string, active: boolean): void {
  emit('select', active ? '' : name)
}
</script>

<template>
  <section class="cl-card" aria-label="文章分类">
    <header class="cl-header">
      <div class="flex min-w-0 items-center gap-2">
        <Layers :size="14" :stroke-width="2" class="shrink-0 text-accent-text" />
        <h2 class="text-[13.5px] font-semibold tracking-[-0.015em] text-ink-primary">文章分类</h2>
      </div>
      <span
        v-if="categories.length > 0"
        class="zg-tabular rounded-full bg-muted px-2 py-0.5 font-mono text-[11px] font-medium text-ink-muted"
      >
        {{ categories.length }}
      </span>
    </header>

    <div class="cl-body">
      <!-- 骨架态 -->
      <div v-if="loading && categories.length === 0" class="space-y-1.5 p-1">
        <div v-for="n in 4" :key="n" class="h-8 rounded-[10px] bg-muted animate-pulse" />
      </div>

      <template v-else>
        <!-- 全部文章 -->
        <button
          type="button"
          class="cl-row is-all"
          :class="{ 'is-active': !activeCategory }"
          :aria-pressed="!activeCategory"
          @click="emit('select', '')"
        >
          <span class="flex min-w-0 items-center gap-2.5">
            <span class="cl-dot" aria-hidden="true" />
            <span class="truncate">全部文章</span>
          </span>
          <span class="cl-count zg-tabular">{{ totalCount }}</span>
        </button>

        <div v-if="categories.length > 0" class="my-1.5 mx-2 border-t border-line-subtle" />

        <!-- 分类列表 -->
        <ul v-if="categories.length > 0" class="space-y-0.5">
          <li v-for="cat in categories" :key="cat.name">
            <button
              type="button"
              class="cl-row"
              :style="getHueStyle(cat.name)"
              :class="{ 'is-active': isTaxonomyEqual(cat.name, activeCategory) }"
              :aria-pressed="isTaxonomyEqual(cat.name, activeCategory)"
              @click="handleSelect(cat.name, isTaxonomyEqual(cat.name, activeCategory))"
            >
              <span class="flex min-w-0 items-center gap-2.5">
                <span class="cl-dot" aria-hidden="true" />
                <span class="truncate">{{ cat.name }}</span>
              </span>
              <span class="cl-count zg-tabular">{{ cat.count }}</span>
            </button>
          </li>
        </ul>

        <p v-else class="px-3 py-4 text-center text-[12.5px] text-ink-faint">
          暂无分类
        </p>
      </template>
    </div>
  </section>
</template>

<style scoped>
.cl-card {
  border-radius: 16px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-card), var(--zg-specular-top);
  overflow: hidden;
  transition: var(--zg-theme-transition);
}

.cl-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 15px 18px 6px;
}

.cl-body {
  padding: 6px 10px 12px;
}

.cl-row {
  display: flex;
  width: 100%;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  height: 36px;
  padding: 0 10px 0 11px;
  border: 0;
  border-radius: 10px;
  background: transparent;
  color: var(--zg-text-secondary);
  font-size: 13px;
  font-weight: 460;
  text-align: left;
  cursor: pointer;
  transition:
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.cl-dot {
  width: 7px;
  height: 7px;
  border-radius: 999px;
  background-color: var(--zg-item-solid, var(--zg-accent));
  flex-shrink: 0;
  opacity: 0.85;
  transition:
    background-color 150ms var(--zg-ease),
    opacity 150ms var(--zg-ease),
    transform 150ms var(--zg-ease),
    box-shadow 150ms var(--zg-ease);
}

.cl-row.is-all:not(.is-active) .cl-dot {
  background-color: var(--zg-border-strong);
  opacity: 0.55;
}

.cl-row:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.cl-row:hover .cl-dot {
  opacity: 1;
  transform: scale(1.08);
}

.cl-row:focus-visible {
  outline: 2px solid var(--zg-item-solid, var(--zg-accent));
  outline-offset: -2px;
}

.cl-row.is-active {
  background-color: var(--zg-item-bg, var(--zg-accent-soft));
  color: var(--zg-item-text, var(--zg-accent-text));
  font-weight: 600;
}

.cl-row.is-active .cl-dot {
  background-color: var(--zg-item-solid, var(--zg-accent));
  opacity: 1;
  transform: scale(1.08);
  box-shadow: 0 0 0 3px var(--zg-item-bg, var(--zg-accent-soft));
}

.cl-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 22px;
  height: 20px;
  padding: 0 6.5px;
  border-radius: 999px;
  background-color: var(--zg-bg-muted);
  font-family: var(--zg-font-mono);
  font-size: 11px;
  font-weight: 500;
  font-variant-numeric: tabular-nums;
  color: var(--zg-text-muted);
  flex-shrink: 0;
  transition: background-color 140ms var(--zg-ease), color 140ms var(--zg-ease);
}

.cl-row.is-active .cl-count {
  background-color: var(--zg-item-bg-hover, var(--zg-accent-soft-hover));
  color: var(--zg-item-text, var(--zg-accent-text));
}
</style>