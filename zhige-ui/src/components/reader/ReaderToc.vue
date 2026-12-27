<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { List } from 'lucide-vue-next'
import type { TocItem } from '@/types/doc'

const props = withDefaults(
  defineProps<{
    items: TocItem[]
    containerEl?: HTMLElement | null
  }>(),
  {
    containerEl: null,
  },
)

const filteredItems = computed(() =>
  props.items.filter((item) => item.id && (item.level === 2 || item.level === 3 || item.level === 4)),
)

const activeId = ref('')

let headingObserver: IntersectionObserver | null = null
let observedHeadings: HTMLElement[] = []
let manualLockUntil = 0
let scrollRafId: number | null = null
const visibleIds = new Set<string>()

function syncActiveByPosition(): void {
  if (observedHeadings.length === 0) return

  // 页面接近底部时高亮最后一个标题，确保底部短章节也能准确命中
  const docEl = document.documentElement
  const nearBottom = window.innerHeight + window.scrollY >= docEl.scrollHeight - 40
  if (nearBottom) {
    activeId.value = observedHeadings[observedHeadings.length - 1]!.id
    return
  }

  // 优先取视口上方阅读区内的第一个可见标题
  const orderIndex = new Map<string, number>()
  observedHeadings.forEach((h, idx) => orderIndex.set(h.id, idx))

  if (visibleIds.size > 0) {
    const sorted = Array.from(visibleIds)
      .filter((id) => orderIndex.has(id))
      .sort((a, b) => (orderIndex.get(a) ?? 0) - (orderIndex.get(b) ?? 0))
    if (sorted[0]) {
      activeId.value = sorted[0]
      return
    }
  }

  // 兜底：取最后一个已经滚过顶栏下方的标题
  const thresholdTop = 108
  let current = observedHeadings[0]!.id
  for (const heading of observedHeadings) {
    if (heading.getBoundingClientRect().top <= thresholdTop) {
      current = heading.id
    } else {
      break
    }
  }
  activeId.value = current
}

function handleWindowScroll(): void {
  if (Date.now() < manualLockUntil) return
  if (scrollRafId !== null) return
  scrollRafId = window.requestAnimationFrame(() => {
    scrollRafId = null
    if (Date.now() < manualLockUntil) return
    syncActiveByPosition()
  })
}

function cleanupObserver(): void {
  headingObserver?.disconnect()
  headingObserver = null
  observedHeadings = []
  visibleIds.clear()
}

async function bindObserver(): Promise<void> {
  cleanupObserver()
  await nextTick()

  if (filteredItems.value.length === 0) {
    activeId.value = ''
    return
  }

  const root = props.containerEl ?? document
  const idSet = new Set(filteredItems.value.map((item) => item.id))
  const candidates = Array.from(root.querySelectorAll<HTMLElement>('h2[id], h3[id], h4[id]'))
  observedHeadings = candidates.filter((el) => idSet.has(el.id))

  if (observedHeadings.length === 0) {
    activeId.value = filteredItems.value[0]?.id ?? ''
    return
  }

  const hashId = window.location.hash ? decodeURIComponent(window.location.hash.slice(1)) : ''
  if (hashId && idSet.has(hashId)) {
    activeId.value = hashId
  } else {
    syncActiveByPosition()
  }

  if (typeof IntersectionObserver === 'undefined') return

  headingObserver = new IntersectionObserver(
    (entries) => {
      for (const entry of entries) {
        const el = entry.target
        if (!(el instanceof HTMLElement) || !el.id) continue
        if (entry.isIntersecting) {
          visibleIds.add(el.id)
        } else {
          visibleIds.delete(el.id)
        }
      }
      if (Date.now() < manualLockUntil) return
      syncActiveByPosition()
    },
    {
      rootMargin: '-76px 0px -65% 0px',
      threshold: [0, 0.1, 1],
    },
  )

  for (const heading of observedHeadings) {
    headingObserver.observe(heading)
  }
}

function scrollToHeading(item: TocItem): void {
  const target = document.getElementById(item.id)
  if (!target) return

  activeId.value = item.id
  manualLockUntil = Date.now() + 650
  target.scrollIntoView({ behavior: 'smooth', block: 'start' })

  const nextHash = `#${item.id}`
  if (window.location.hash !== nextHash) {
    window.history.replaceState(null, '', nextHash)
  }
}

watch(
  [() => filteredItems.value, () => props.containerEl],
  () => {
    void bindObserver()
  },
  { immediate: true, flush: 'post' },
)

onMounted(() => {
  window.addEventListener('scroll', handleWindowScroll, { passive: true })
})

onBeforeUnmount(() => {
  window.removeEventListener('scroll', handleWindowScroll)
  if (scrollRafId !== null) {
    window.cancelAnimationFrame(scrollRafId)
    scrollRafId = null
  }
  cleanupObserver()
})
</script>

<template>
  <nav v-if="filteredItems.length > 0" class="rtoc-wrap" aria-label="本页大纲">
    <div class="rtoc-heading">
      <List :size="13" class="rtoc-heading-icon" />
      <span>本页大纲</span>
    </div>

    <ul class="rtoc-list">
      <li
        v-for="item in filteredItems"
        :key="item.id"
        class="rtoc-item"
        :class="{ 'is-active': activeId === item.id }"
      >
        <a
          :href="`#${item.id}`"
          class="rtoc-link"
          :class="{
            'is-active': activeId === item.id,
            'is-h3': item.level === 3,
            'is-h4': item.level === 4,
          }"
          :title="item.title"
          @click.prevent="scrollToHeading(item)"
        >
          <span class="rtoc-link-text">{{ item.title }}</span>
        </a>
      </li>
    </ul>
  </nav>
</template>

<style scoped>
.rtoc-wrap {
  width: 100%;
}

.rtoc-heading {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
  font-size: 12px;
  font-weight: 620;
  color: var(--zg-text-primary);
  letter-spacing: 0.015em;
}

.rtoc-heading-icon {
  color: var(--zg-text-faint);
}

.rtoc-list {
  position: relative;
  display: flex;
  flex-direction: column;
  margin: 0;
  padding: 0;
  border-left: 1px solid var(--zg-border-default);
}

.rtoc-item {
  position: relative;
  list-style: none;
}

.rtoc-item.is-active::before {
  content: "";
  position: absolute;
  left: -1px;
  top: 5px;
  bottom: 5px;
  width: 2px;
  border-radius: 999px;
  background-color: var(--zg-accent);
  transition: top 160ms var(--zg-ease), bottom 160ms var(--zg-ease);
}

.rtoc-link {
  display: block;
  padding: 4.5px 0 4.5px 13px;
  font-size: 12.5px;
  line-height: 1.48;
  color: var(--zg-text-muted);
  text-decoration: none;
  transition: color 140ms var(--zg-ease);
}

.rtoc-link-text {
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.rtoc-link:hover {
  color: var(--zg-text-primary);
}

.rtoc-link.is-h3 {
  padding-left: 23px;
  font-size: 12px;
}

.rtoc-link.is-h4 {
  padding-left: 33px;
  font-size: 11.75px;
  color: var(--zg-text-faint);
}

.rtoc-link.is-active {
  color: var(--zg-accent-text);
  font-weight: 560;
}
</style>
