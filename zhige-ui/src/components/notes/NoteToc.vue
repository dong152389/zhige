<script setup lang="ts">
/**
 * 笔记阅读页大纲（TOC）组件，同时支持桌面端右侧常驻栏与移动端/窄屏右侧抽屉模式。
 * 结合 IntersectionObserver 与滚动位置计算实现标题自动高亮、平滑锚点跳转及 URL hash 同步。
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { List } from 'lucide-vue-next'
import type { TocItem } from '@/types/doc'

const props = withDefaults(
  defineProps<{
    /** 文档提取的大纲标题列表。 */
    items: TocItem[]
    /** 正文 DOM 容器，用于限定标题元素扫描范围。 */
    containerEl?: HTMLElement | null
    /** 是否启用滚动监听与 IntersectionObserver 自动高亮（抽屉镜像实例可关闭以避免重复观察）。 */
    observe?: boolean
    /** 当 observe 为 false 时由外部传入的当前激活标题 ID。 */
    activeId?: string
    /** 是否隐藏组件顶部的「大纲」小标题（如抽屉自带头部时可隐藏）。 */
    hideHeading?: boolean
    /** 是否启用面向触控/抽屉场景的宽松点击热区样式。 */
    comfortable?: boolean
  }>(),
  {
    containerEl: null,
    observe: true,
    activeId: '',
    hideHeading: false,
    comfortable: false,
  },
)

const emit = defineEmits<{
  (e: 'active-change', id: string): void
  (e: 'select', item: TocItem): void
}>()

const navRef = ref<HTMLElement | null>(null)

const filteredItems = computed(() =>
  props.items.filter((item) => item.id && (item.level === 2 || item.level === 3 || item.level === 4)),
)

const internalActiveId = ref('')

const resolvedActiveId = computed(() =>
  props.observe ? internalActiveId.value : (props.activeId || internalActiveId.value),
)

watch(internalActiveId, (id) => {
  if (props.observe) {
    emit('active-change', id)
  }
})

let headingObserver: IntersectionObserver | null = null
let observedHeadings: HTMLElement[] = []
let manualLockUntil = 0
let scrollRafId: number | null = null
let resizeMediaQuery: MediaQueryList | null = null
const visibleIds = new Set<string>()

/**
 * 计算当前视口顶部吸顶栏（顶栏 + 窄屏吸顶大纲条）总偏移高度，
 * 保证移动端与桌面端的标题高亮判定阈值与 scroll-margin-top 保持一致。
 *
 * @returns 顶部固定栏像素总高度
 */
function getStickyTopOffset(): number {
  const headerHeight = 60
  const mobileBarHeight = window.innerWidth < 1280 ? 42 : 0
  return headerHeight + mobileBarHeight
}

/** 依据当前视口滚动位置与可见标题集合同步激活的大纲标题 ID。 */
function syncActiveByPosition(): void {
  if (!props.observe || observedHeadings.length === 0) return

  const docEl = document.documentElement
  const nearBottom = window.innerHeight + window.scrollY >= docEl.scrollHeight - 40
  if (nearBottom) {
    internalActiveId.value = observedHeadings[observedHeadings.length - 1]!.id
    return
  }

  const orderIndex = new Map<string, number>()
  observedHeadings.forEach((h, idx) => orderIndex.set(h.id, idx))

  if (visibleIds.size > 0) {
    const sorted = Array.from(visibleIds)
      .filter((id) => orderIndex.has(id))
      .sort((a, b) => (orderIndex.get(a) ?? 0) - (orderIndex.get(b) ?? 0))
    if (sorted[0]) {
      internalActiveId.value = sorted[0]
      return
    }
  }

  const thresholdTop = getStickyTopOffset() + 48
  let current = observedHeadings[0]!.id
  for (const heading of observedHeadings) {
    if (heading.getBoundingClientRect().top <= thresholdTop) {
      current = heading.id
    } else {
      break
    }
  }
  internalActiveId.value = current
}

/** 使用 requestAnimationFrame 节流响应窗口滚动事件以刷新大纲高亮。 */
function handleWindowScroll(): void {
  if (!props.observe) return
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
  if (!props.observe) return
  await nextTick()

  if (filteredItems.value.length === 0) {
    internalActiveId.value = ''
    return
  }

  const root = props.containerEl ?? document
  const idSet = new Set(filteredItems.value.map((item) => item.id))
  const candidates = Array.from(root.querySelectorAll<HTMLElement>('h2[id], h3[id], h4[id]'))
  observedHeadings = candidates.filter((el) => idSet.has(el.id))

  if (observedHeadings.length === 0) {
    internalActiveId.value = filteredItems.value[0]?.id ?? ''
    return
  }

  const hashId = window.location.hash ? decodeURIComponent(window.location.hash.slice(1)) : ''
  if (hashId && idSet.has(hashId)) {
    internalActiveId.value = hashId
  } else {
    syncActiveByPosition()
  }

  if (typeof IntersectionObserver === 'undefined') return

  const topMargin = getStickyTopOffset() + 16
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
      rootMargin: `-${topMargin}px 0px -65% 0px`,
      threshold: [0, 0.1, 1],
    },
  )

  for (const heading of observedHeadings) {
    headingObserver.observe(heading)
  }
}

/**
 * 将大纲列表内当前处于激活态的条目平滑定位至自身滚动容器的可视范围内。
 *
 * @returns 异步定位完成后的 Promise
 */
async function scrollActiveLinkIntoView(): Promise<void> {
  await nextTick()
  const activeLink = navRef.value?.querySelector<HTMLElement>('.ntoc-link.is-active')
  activeLink?.scrollIntoView({ block: 'nearest' })
}

/**
 * 平滑滚动至指定大纲标题，并在短暂锁定窗口内防止自动高亮抖动，同时同步 URL hash。
 *
 * @param item 目标大纲标题项
 */
function scrollToHeading(item: TocItem): void {
  const target = document.getElementById(item.id)
  if (!target) return

  internalActiveId.value = item.id
  manualLockUntil = Date.now() + 650
  target.scrollIntoView({ behavior: 'smooth', block: 'start' })

  const nextHash = `#${item.id}`
  if (window.location.hash !== nextHash) {
    window.history.replaceState(null, '', nextHash)
  }
}

/**
 * 处理用户点击大纲条目事件；监听实例直接执行滚动定位，镜像实例先通知父级协调关闭抽屉与滚动。
 *
 * @param item 被点击的大纲标题项
 */
function handleItemClick(item: TocItem): void {
  if (props.observe) {
    scrollToHeading(item)
  }
  emit('select', item)
}

/** 视口跨越 xl（1280px）断点时重新绑定观察器以适配不同的顶部吸顶栏偏移。 */
function handleBreakpointChange(): void {
  if (props.observe) {
    void bindObserver()
  }
}

defineExpose({
  scrollToHeading,
})

watch(
  [() => filteredItems.value, () => props.containerEl, () => props.observe],
  () => {
    void bindObserver()
  },
  { immediate: true, flush: 'post' },
)

onMounted(() => {
  if (props.observe) {
    window.addEventListener('scroll', handleWindowScroll, { passive: true })
    if (typeof window.matchMedia === 'function') {
      resizeMediaQuery = window.matchMedia('(min-width: 1280px)')
      resizeMediaQuery.addEventListener('change', handleBreakpointChange)
    }
  } else {
    void scrollActiveLinkIntoView()
  }
})

onBeforeUnmount(() => {
  window.removeEventListener('scroll', handleWindowScroll)
  resizeMediaQuery?.removeEventListener('change', handleBreakpointChange)
  resizeMediaQuery = null
  if (scrollRafId !== null) {
    window.cancelAnimationFrame(scrollRafId)
    scrollRafId = null
  }
  cleanupObserver()
})
</script>

<template>
  <nav
    v-if="filteredItems.length > 0"
    ref="navRef"
    class="ntoc-wrap"
    :class="{ 'is-comfortable': comfortable }"
    aria-label="大纲"
  >
    <div v-if="!hideHeading" class="ntoc-heading">
      <List :size="13" class="ntoc-heading-icon" />
      <span>大纲</span>
    </div>

    <ul class="ntoc-list">
      <li
        v-for="item in filteredItems"
        :key="item.id"
        class="ntoc-item"
        :class="{ 'is-active': resolvedActiveId === item.id }"
      >
        <a
          :href="`#${item.id}`"
          class="ntoc-link"
          :class="{
            'is-active': resolvedActiveId === item.id,
            'is-h3': item.level === 3,
            'is-h4': item.level === 4,
          }"
          :title="item.title"
          @click.prevent="handleItemClick(item)"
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
  transition: color 140ms var(--zg-ease), background-color 140ms var(--zg-ease);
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

/* 移动端 / 窄屏抽屉触控宽松模式 */
.ntoc-wrap.is-comfortable .ntoc-link {
  padding: 7.5px 8px 7.5px 14px;
  border-radius: 0 7px 7px 0;
  font-size: 13.5px;
  line-height: 1.5;
}

.ntoc-wrap.is-comfortable .ntoc-link.is-h3 {
  padding-left: 26px;
  font-size: 13px;
}

.ntoc-wrap.is-comfortable .ntoc-link.is-h4 {
  padding-left: 38px;
  font-size: 12.5px;
}

.ntoc-wrap.is-comfortable .ntoc-link:hover {
  background-color: var(--zg-bg-hover);
}

.ntoc-wrap.is-comfortable .ntoc-link.is-active {
  background-color: var(--zg-accent-soft);
}

.ntoc-wrap.is-comfortable .ntoc-item.is-active::before {
  top: 6px;
  bottom: 6px;
}
</style>
