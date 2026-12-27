<script setup lang="ts">
import { Layers } from 'lucide-vue-next'
import type { TaxonomyCount } from '@/types/site'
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

function handleSelect(name: string, active: boolean): void {
  emit('select', active ? '' : name)
}
</script>

<template>
  <section class="cl-card" aria-label="文章分类">
    <header class="cl-header">
      <div class="flex min-w-0 items-center gap-2">
        <span class="cl-header-icon">
          <Layers :size="13.5" :stroke-width="2" />
        </span>
        <h2 class="text-[13.5px] font-semibold tracking-tight text-ink-primary">文章分类</h2>
      </div>
      <span
        v-if="categories.length > 0"
        class="rounded-full bg-muted px-2 py-0.5 font-mono text-[11px] font-medium text-ink-muted"
      >
        {{ categories.length }}
      </span>
    </header>

    <div class="cl-body">
      <!-- 骨架态 -->
      <div v-if="loading && categories.length === 0" class="space-y-1.5 p-1">
        <div v-for="n in 4" :key="n" class="h-8 rounded-md bg-muted animate-pulse" />
      </div>

      <template v-else>
        <!-- 全部文章 -->
        <button
          type="button"
          class="cl-row"
          :class="{ 'is-active': !activeCategory }"
          :aria-pressed="!activeCategory"
          @click="emit('select', '')"
        >
          <span class="truncate">全部文章</span>
          <span class="cl-count">{{ totalCount }}</span>
        </button>

        <div v-if="categories.length > 0" class="my-1.5 border-t border-line-subtle" />

        <!-- 分类列表 -->
        <ul v-if="categories.length > 0" class="space-y-0.5">
          <li v-for="cat in categories" :key="cat.name">
            <button
              type="button"
              class="cl-row"
              :class="{ 'is-active': isTaxonomyEqual(cat.name, activeCategory) }"
              :aria-pressed="isTaxonomyEqual(cat.name, activeCategory)"
              @click="handleSelect(cat.name, isTaxonomyEqual(cat.name, activeCategory))"
            >
              <span class="truncate">{{ cat.name }}</span>
              <span class="cl-count">{{ cat.count }}</span>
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
  border-radius: var(--zg-radius-lg);
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-soft);
  overflow: hidden;
}

.cl-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 12px 16px;
  border-bottom: 1px solid var(--zg-border-subtle);
}

.cl-header-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 6px;
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.cl-body {
  padding: 8px;
}

.cl-row {
  position: relative;
  display: flex;
  width: 100%;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  height: 34px;
  padding: 0 10px 0 12px;
  border: 0;
  border-radius: var(--zg-radius-md);
  background: transparent;
  color: var(--zg-text-secondary);
  font-size: 13px;
  font-weight: 450;
  text-align: left;
  cursor: pointer;
  transition:
    background-color 130ms var(--zg-ease),
    color 130ms var(--zg-ease);
}

.cl-row::before {
  content: "";
  position: absolute;
  left: 3px;
  top: 8px;
  bottom: 8px;
  width: 2.5px;
  border-radius: 999px;
  background-color: var(--zg-accent);
  opacity: 0;
  transform: scaleY(0.5);
  transition: opacity 150ms var(--zg-ease), transform 150ms var(--zg-ease);
}

.cl-row:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.cl-row:focus-visible {
  outline: 2px solid var(--zg-accent);
  outline-offset: -2px;
}

.cl-row.is-active {
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-weight: 590;
}

.cl-row.is-active::before {
  opacity: 1;
  transform: scaleY(1);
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
  color: var(--zg-text-muted);
  flex-shrink: 0;
  transition: background-color 130ms var(--zg-ease), color 130ms var(--zg-ease);
}

.cl-row.is-active .cl-count {
  background-color: var(--zg-accent-soft-hover);
  color: var(--zg-accent-text);
}
</style>