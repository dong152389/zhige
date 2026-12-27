<script setup lang="ts">
/**
 * 笔记阅读页底部上下篇导航组件。
 * 展示同一目录顺序下的上一篇与下一篇文章快捷跳转卡片。
 */
import { ArrowLeft, ArrowRight } from 'lucide-vue-next'
import type { NoteNavLink } from '@/types/note'

defineProps<{
  prevDoc: NoteNavLink | null
  nextDoc: NoteNavLink | null
}>()

/**
 * 根据文章 Slug 构造安全的笔记阅读页路径。
 *
 * @param slug 目标文章唯一 Slug
 * @returns 编码后的路由路径字符串
 */
function notePath(slug: string): string {
  return `/notes/${encodeURIComponent(slug)}`
}
</script>

<template>
  <nav v-if="prevDoc || nextDoc" class="npn-grid" aria-label="上下篇导航">
    <RouterLink v-if="prevDoc" :to="notePath(prevDoc.slug)" class="npn-card">
      <span class="npn-label">
        <ArrowLeft :size="13" class="npn-arrow is-prev" />
        <span>上一篇</span>
      </span>
      <span class="npn-title">{{ prevDoc.title }}</span>
    </RouterLink>
    <div v-else class="npn-spacer" />

    <RouterLink v-if="nextDoc" :to="notePath(nextDoc.slug)" class="npn-card is-next">
      <span class="npn-label">
        <span>下一篇</span>
        <ArrowRight :size="13" class="npn-arrow is-next" />
      </span>
      <span class="npn-title">{{ nextDoc.title }}</span>
    </RouterLink>
    <div v-else class="npn-spacer" />
  </nav>
</template>

<style scoped>
.npn-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
  padding-top: 26px;
  border-top: 1px solid var(--zg-border-default);
}

.npn-card {
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 15px 17px;
  border-radius: var(--zg-radius-lg);
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  text-decoration: none;
  min-width: 0;
  transition: border-color 150ms var(--zg-ease), background-color 150ms var(--zg-ease);
}

.npn-card:hover {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
}

.npn-card.is-next {
  align-items: flex-end;
  text-align: right;
}

.npn-label {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  font-weight: 520;
  color: var(--zg-text-faint);
}

.npn-arrow {
  transition: transform 160ms var(--zg-ease), color 150ms var(--zg-ease);
}

.npn-card:hover .npn-arrow.is-prev {
  transform: translateX(-3px);
  color: var(--zg-accent-text);
}

.npn-card:hover .npn-arrow.is-next {
  transform: translateX(3px);
  color: var(--zg-accent-text);
}

.npn-title {
  font-size: 14px;
  font-weight: 590;
  color: var(--zg-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100%;
  transition: color 150ms var(--zg-ease);
}

.npn-card:hover .npn-title {
  color: var(--zg-accent-text);
}

@media (max-width: 640px) {
  .npn-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .npn-spacer {
    display: none;
  }

  .npn-card.is-next {
    align-items: flex-start;
    text-align: left;
  }
}
</style>
