<script setup lang="ts">
import { ArrowLeft, ArrowRight } from 'lucide-vue-next'
import type { DocNavLink } from '@/types/reader'

defineProps<{
  username: string
  bookSlug: string
  prevDoc: DocNavLink | null
  nextDoc: DocNavLink | null
}>()

function docPath(username: string, bookSlug: string, slug: string): string {
  return `/@${encodeURIComponent(username)}/${encodeURIComponent(bookSlug)}/${encodeURIComponent(slug)}`
}
</script>

<template>
  <nav v-if="prevDoc || nextDoc" class="rpn-grid" aria-label="上下篇导航">
    <RouterLink
      v-if="prevDoc"
      :to="docPath(username, bookSlug, prevDoc.slug)"
      class="rpn-card"
    >
      <span class="rpn-label">
        <ArrowLeft :size="13" class="rpn-arrow is-prev" />
        <span>上一篇</span>
      </span>
      <span class="rpn-title">{{ prevDoc.title }}</span>
    </RouterLink>
    <div v-else class="rpn-spacer" />

    <RouterLink
      v-if="nextDoc"
      :to="docPath(username, bookSlug, nextDoc.slug)"
      class="rpn-card is-next"
    >
      <span class="rpn-label">
        <span>下一篇</span>
        <ArrowRight :size="13" class="rpn-arrow is-next" />
      </span>
      <span class="rpn-title">{{ nextDoc.title }}</span>
    </RouterLink>
    <div v-else class="rpn-spacer" />
  </nav>
</template>

<style scoped>
.rpn-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
  padding-top: 26px;
  border-top: 1px solid var(--zg-border-default);
}

.rpn-card {
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 15px 17px;
  border-radius: var(--zg-radius-lg);
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  text-decoration: none;
  min-width: 0;
  transition: border-color 150ms var(--zg-ease), background-color 150ms var(--zg-ease),
    transform 150ms var(--zg-ease);
}

.rpn-card:hover {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
}

.rpn-card.is-next {
  align-items: flex-end;
  text-align: right;
}

.rpn-label {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  font-weight: 520;
  color: var(--zg-text-faint);
}

.rpn-arrow {
  transition: transform 160ms var(--zg-ease), color 150ms var(--zg-ease);
}

.rpn-card:hover .rpn-arrow.is-prev {
  transform: translateX(-3px);
  color: var(--zg-accent-text);
}

.rpn-card:hover .rpn-arrow.is-next {
  transform: translateX(3px);
  color: var(--zg-accent-text);
}

.rpn-title {
  font-size: 14px;
  font-weight: 590;
  color: var(--zg-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100%;
  transition: color 150ms var(--zg-ease);
}

.rpn-card:hover .rpn-title {
  color: var(--zg-accent-text);
}

@media (max-width: 640px) {
  .rpn-grid {
    grid-template-columns: minmax(0, 1fr);
  }

  .rpn-spacer {
    display: none;
  }

  .rpn-card.is-next {
    align-items: flex-start;
    text-align: left;
  }
}
</style>
