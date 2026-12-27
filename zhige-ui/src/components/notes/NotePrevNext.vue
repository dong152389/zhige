<script setup lang="ts">
/**
 * 笔记阅读页底部上下篇导航组件。
 * 展示同一目录顺序下的上一篇与下一篇文章快捷跳转卡片，支持按主题色相键动态联动局部强调色。
 */
import { computed } from 'vue'
import { ChevronLeft, ChevronRight } from 'lucide-vue-next'
import type { NoteNavLink } from '@/types/note'
import { getHueStyle, type HueStyleVars } from '@/utils/palette'

/**
 * 上下篇导航组件入参定义。
 */
interface NotePrevNextProps {
  /** 上一篇文章导航信息，不存在时为 null */
  prevDoc: NoteNavLink | null
  /** 下一篇文章导航信息，不存在时为 null */
  nextDoc: NoteNavLink | null
  /** 可选的主题色相映射键名（如分类名或文章标题），缺省时回退至品牌青翠强调色 */
  accentKey?: string
}

const props = defineProps<NotePrevNextProps>()

/**
 * 根据传入的色相键名生成局部 CSS 变量对象，使悬停态与全站 8 色语义调色板保持一致。
 */
const accentStyle = computed<HueStyleVars | undefined>(() => {
  const key = props.accentKey?.trim()
  return key ? getHueStyle(key) : undefined
})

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
  <nav v-if="prevDoc || nextDoc" class="npn-grid" :style="accentStyle" aria-label="上下篇导航">
    <RouterLink v-if="prevDoc" :to="notePath(prevDoc.slug)" class="npn-card is-prev">
      <span class="npn-icon-pill" aria-hidden="true">
        <ChevronLeft :size="16" :stroke-width="2" class="npn-chevron is-prev" />
      </span>
      <span class="npn-text">
        <span class="npn-label">上一篇</span>
        <span class="npn-title">{{ prevDoc.title }}</span>
      </span>
    </RouterLink>
    <div v-else class="npn-spacer" aria-hidden="true" />

    <RouterLink v-if="nextDoc" :to="notePath(nextDoc.slug)" class="npn-card is-next">
      <span class="npn-text">
        <span class="npn-label">下一篇</span>
        <span class="npn-title">{{ nextDoc.title }}</span>
      </span>
      <span class="npn-icon-pill" aria-hidden="true">
        <ChevronRight :size="16" :stroke-width="2" class="npn-chevron is-next" />
      </span>
    </RouterLink>
    <div v-else class="npn-spacer" aria-hidden="true" />
  </nav>
</template>

<style scoped>
.npn-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
  padding-top: 28px;
  border-top: 1px solid var(--zg-border-subtle);
}

.npn-card {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 13px 16px;
  min-width: 0;
  border-radius: 12px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-soft), var(--zg-specular-top);
  text-decoration: none;
  transition:
    transform 180ms var(--zg-ease),
    border-color 180ms var(--zg-ease),
    box-shadow 180ms var(--zg-ease),
    background-color 180ms var(--zg-ease);
}

.npn-card:hover,
.npn-card:focus-visible {
  transform: translateY(-1.5px);
  border-color: var(--zg-item-border, var(--zg-accent-border));
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-card), var(--zg-specular-top);
}

.npn-card:active {
  transform: translateY(0);
  box-shadow: var(--zg-shadow-soft), var(--zg-specular-top);
}

.npn-card:focus-visible {
  outline: 2px solid var(--zg-item-solid, var(--zg-accent));
  outline-offset: 2px;
}

.npn-card.is-next .npn-text {
  align-items: flex-end;
  text-align: right;
}

.npn-icon-pill {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 9px;
  border: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-muted);
  transition:
    background-color 180ms var(--zg-ease),
    border-color 180ms var(--zg-ease),
    color 180ms var(--zg-ease);
}

.npn-card:hover .npn-icon-pill,
.npn-card:focus-visible .npn-icon-pill {
  background-color: var(--zg-item-bg, var(--zg-accent-soft));
  border-color: var(--zg-item-border, var(--zg-accent-border));
  color: var(--zg-item-text, var(--zg-accent-text));
}

.npn-chevron {
  transition: transform 180ms var(--zg-ease);
}

.npn-card:hover .npn-chevron.is-prev,
.npn-card:focus-visible .npn-chevron.is-prev {
  transform: translateX(-2px);
}

.npn-card:hover .npn-chevron.is-next,
.npn-card:focus-visible .npn-chevron.is-next {
  transform: translateX(2px);
}

.npn-text {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  flex: 1;
  min-width: 0;
}

.npn-label {
  font-size: 11.5px;
  font-weight: 500;
  line-height: 1.3;
  letter-spacing: 0.02em;
  color: var(--zg-text-muted);
}

.npn-title {
  max-width: 100%;
  font-size: 14px;
  font-weight: 600;
  line-height: 1.4;
  letter-spacing: -0.01em;
  color: var(--zg-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  transition: color 180ms var(--zg-ease);
}

.npn-card:hover .npn-title,
.npn-card:focus-visible .npn-title {
  color: var(--zg-item-text, var(--zg-accent-text));
}

@media (max-width: 640px) {
  .npn-grid {
    grid-template-columns: minmax(0, 1fr);
    gap: 10px;
  }

  .npn-spacer {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .npn-card,
  .npn-icon-pill,
  .npn-chevron,
  .npn-title {
    transition: none;
  }

  .npn-card:hover,
  .npn-card:focus-visible,
  .npn-card:active,
  .npn-card:hover .npn-chevron.is-prev,
  .npn-card:focus-visible .npn-chevron.is-prev,
  .npn-card:hover .npn-chevron.is-next,
  .npn-card:focus-visible .npn-chevron.is-next {
    transform: none;
  }
}
</style>
