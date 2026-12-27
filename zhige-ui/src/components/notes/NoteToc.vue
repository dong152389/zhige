<script setup lang="ts">
/**
 * 笔记阅读页右侧大纲（TOC）组件。
 * 结合 IntersectionObserver 与滚动位置计算实现标题自动高亮、平滑锚点跳转及 URL hash 同步。
 */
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

const emit = defineEmits<{
  (e: 'active-change', id: string): void
}>()

const filteredItems = computed(() =>
  props.items.filter((item) => item.id && (item.level === 2 || item.level === 3 || item.level === 4)),
)

const activeId = ref('')

watch(activeId, (id) => {
  emit('active-change', id)
})

let headingObserver: IntersectionObserver | null = null
let observedHeadings: HTMLElement[] = []
let manualLockUntil = 0
let scrollRafId: number | null = null
const visibleIds = new Set<string>()

/** 依据当前视口滚动位置与可见标题集合同步激活的大纲标题 ID。 */
function syncActiveByPosition(): void {
  if (observedHeadings.length === 0) return

  const docEl = document.documentElement
  const nearBottom = window.innerHeight + window.scrollY >= docEl.scrollHeight - 40
  if (nearBottom) {
    activeId.value = observedHeadings[observedHeadings.length - 1]!.id
    return
  }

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

/** 使用 requestAnimationFrame 节流响应窗口滚动事件以刷新大纲高亮。 */
function handleWindowScroll(): void {
  if (Date.now() < manualLockUntil) return
  if (scrollRafId !== null) return
  scrollRafId = window.requestAnimationFrame(() => {
    scrollRafId = null
    if (Date.now() < manualLockUntil) return
    syncActiveByPosition()
  })
}

/** 断开现有的标题交叉观察器并清空缓存引用。 */
function cleanupObserver(): void {
  headingObserver?.disconnect()
  headingObserver = null
  observedHeadings = []
  visibleIds.clear()
}

/**
 * 重新扫描正文中的 H2–H4 标题元素并绑定 IntersectionObserver。
 *
 * @returns 异步绑定完成后的 Promise
 */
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

/**
 * 点击大纲项时平滑滚动至对应标题，并在短暂锁定窗口内防止自动高亮抖动。
 *
 * @param item 被点击的大纲标题项
 */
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
  <nav v-if="filteredItems.length > 0" class="ntoc-wrap" aria-label="大纲">
    <div class="ntoc-heading">
      <List :size="13" class="ntoc-heading-icon" />
      <span>大纲</span>
    </div>

    <ul class="ntoc-list">
      <li
        v-for="item in filteredItems"
        :key="item.id"
        class="ntoc-item"
        :class="{ 'is-active': activeId === item.id }"
      >
        <a
          :href="`#${item.id}`"
          class="ntoc-link"
          :class="{
            'is-active': activeId === item.id,
            'is-h3': item.level === 3,
            'is-h4': item.level === 4,
          }"
          :title="item.title"
          @click.prevent="scrollToHeading(item)"
        >
          <span class="ntoc-link-text">{{ item.title }}</span>
        </a>
      </li>
    </ul>
  </nav>
</template>

<style scoped>
.ntoc-wrap {
  width: 100%;
}

.ntoc-heading {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
  font-size: 12px;
  font-weight: 620;
  color: var(--zg-text-primary);
  letter-spacing: 0.015em;
}

.ntoc-heading-icon {
  color: var(--zg-text-faint);
}

.ntoc-list {
  position: relative;
  display: flex;
  flex-direction: column;
  margin: 0;
  padding: 0;
  border-left: 1px solid var(--zg-border-default);
}

.ntoc-item {
  position: relative;
  list-style: none;
}

.ntoc-item.is-active::before {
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

.ntoc-link {
  display: block;
  padding: 4.5px 0 4.5px 13px;
  font-size: 12.5px;
  line-height: 1.48;
  color: var(--zg-text-muted);
  text-decoration: none;
  transition: color 140ms var(--zg-ease);
}

.ntoc-link-text {
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.ntoc-link:hover {
  color: var(--zg-text-primary);
}

.ntoc-link.is-h3 {
  padding-left: 23px;
  font-size: 12px;
}

.ntoc-link.is-h4 {
  padding-left: 33px;
  font-size: 11.75px;
  color: var(--zg-text-faint);
}

.ntoc-link.is-active {
  color: var(--zg-accent-text);
  font-weight: 560;
}
</style>
