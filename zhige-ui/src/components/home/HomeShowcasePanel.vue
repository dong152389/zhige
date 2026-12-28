<script setup lang="ts">
/**
 * 首页一体化专题导览 Bento 与签名阅读进度面板组件。
 * 左侧支持悬浮/点击切换一级专题，中部按二级子分组筛选并缓存精选文章，右侧根据登录态展示阅读进度或品牌引导卡。
 */
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import {
  ArrowRight,
  BookOpen,
  ChevronRight,
  FilePlus2,
  FileText,
  FolderTree,
  LogIn,
  RotateCcw,
} from 'lucide-vue-next'
import { getReadProgressSummary } from '@/api/progress'
import { getHomeSectionDocs } from '@/api/site'
import BrandMark from '@/components/common/BrandMark.vue'
import { useAuthStore } from '@/stores/auth'
import type { ReadProgressItem, ReadProgressSummary } from '@/types/progress'
import type { HomeShowcaseSection, ShowcaseDoc, SiteInfo } from '@/types/site'
import { formatWordCount, getAvatarInitial } from '@/utils/format'
import { getHueStyle } from '@/utils/palette'

const ALL_SUBGROUP_KEY = '__all__'
const SECTION_DOCS_LIMIT = 6
const HOVER_SWITCH_DELAY_MS = 85
const RING_RADIUS = 19
const RING_CIRCUMFERENCE = 2 * Math.PI * RING_RADIUS

const props = withDefaults(
  defineProps<{
    sections: HomeShowcaseSection[]
    site: SiteInfo
    totalPublishedDocs: number
    firstDocSlug: string | null
    loading?: boolean
    creatingNote?: boolean
  }>(),
  {
    loading: false,
    creatingNote: false,
  },
)

const emit = defineEmits<{
  (e: 'create-note'): void
}>()

const route = useRoute()
const authStore = useAuthStore()

const activeSectionId = ref('')
const activeSubGroupId = ref('')
const displayedDocs = ref<ShowcaseDoc[]>([])
const docsLoading = ref(false)
const docsError = ref('')

const sectionDocsCache = new Map<string, ShowcaseDoc[]>()
let docsReqSeq = 0
let hoverSwitchTimer: number | null = null

const progressSummary = ref<ReadProgressSummary | null>(null)
const progressLoading = ref(false)
const progressError = ref('')
let progressReqSeq = 0

const activeSection = computed<HomeShowcaseSection | null>(() => {
  if (!props.sections.length) return null
  return (
    props.sections.find((sec) => sec.id === activeSectionId.value) ??
    props.sections[0] ??
    null
  )
})

const startReadTarget = computed(() =>
  props.firstDocSlug ? `/notes/${encodeURIComponent(props.firstDocSlug)}` : '/notes',
)

const userAvatarInitial = computed(() =>
  getAvatarInitial(authStore.user?.nickname || props.site.ownerNickname),
)

const clampedOverallPercent = computed(() =>
  Math.max(0, Math.min(100, Math.round(progressSummary.value?.overallPercent ?? 0))),
)

const ringDashOffset = computed(
  () => RING_CIRCUMFERENCE * (1 - clampedOverallPercent.value / 100),
)

const topSectionProgress = computed(() =>
  (progressSummary.value?.sectionProgress ?? []).slice(0, 2),
)

const recentReadItems = computed(() =>
  (progressSummary.value?.recentReads ?? []).slice(0, 3),
)

/**
 * 构造专题与二级子分组精选文章的本地缓存键。
 *
 * @param sectionId 一级专题 ID
 * @param subGroupId 二级子分组 ID（空串表示全部）
 * @returns 唯一缓存键字符串
 */
function buildCacheKey(sectionId: string, subGroupId: string): string {
  return `${sectionId}:${subGroupId || ALL_SUBGROUP_KEY}`
}

/**
 * 计算点击「进入完整目录」时跳转的路由目标。
 *
 * @param section 当前激活的一级专题对象
 * @returns 路由路径字符串或包含专题查询参数的路由对象
 */
function getSectionEnterTarget(section: HomeShowcaseSection): string | { path: string; query: { section: string } } {
  if (section.firstDocSlug) {
    return `/notes/${encodeURIComponent(section.firstDocSlug)}`
  }
  return { path: '/notes', query: { section: section.slug } }
}

/**
 * 计算继续阅读条目的跳转目标，若存在上次阅读标题锚点则附带 hash。
 *
 * @param item 最近阅读进度记录
 * @returns 路由路径字符串或带 hash 的路由对象
 */
function getResumeTarget(item: ReadProgressItem): string | { path: string; hash: string } {
  const path = `/notes/${encodeURIComponent(item.slug)}`
  const headingId = item.lastHeadingId?.trim()
  if (headingId) {
    return { path, hash: `#${headingId}` }
  }
  return path
}

/**
 * 提取精选文章卡片徽标展示的单字符首字母或首字。
 *
 * @param doc 精选文章摘要对象
 * @returns 大写单字符徽标文本
 */
function getMonogram(doc: ShowcaseDoc): string {
  const raw = (doc.subGroupTitle || doc.category || doc.title || '笔').trim()
  if (!raw) return '笔'
  return raw.slice(0, 1).toUpperCase()
}

/**
 * 点击右侧品牌引导卡标识时，若当前已处于无查询参数的首页则平滑滚动回页面顶部。
 */
function handleBrandClick(): void {
  if (route.path === '/' && Object.keys(route.query).length === 0) {
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }
}

/** 清理悬停延迟切换专题的定时器。 */
function clearHoverSwitchTimer(): void {
  if (hoverSwitchTimer !== null) {
    window.clearTimeout(hoverSwitchTimer)
    hoverSwitchTimer = null
  }
}

/**
 * 在鼠标悬停一级专题时做短暂防抖，避免快速扫过导致面板闪烁切换。
 *
 * @param sectionId 目标一级专题 ID
 */
function scheduleSectionHover(sectionId: string): void {
  if (activeSectionId.value === sectionId) return
  clearHoverSwitchTimer()
  hoverSwitchTimer = window.setTimeout(() => {
    hoverSwitchTimer = null
    selectSection(sectionId)
  }, HOVER_SWITCH_DELAY_MS)
}

/**
 * 切换当前激活的一级专题并恢复展示该专题全部精选文章。
 *
 * @param sectionId 目标一级专题 ID
 */
function selectSection(sectionId: string): void {
  clearHoverSwitchTimer()
  if (activeSectionId.value === sectionId && activeSubGroupId.value === '') return
  activeSectionId.value = sectionId
  activeSubGroupId.value = ''
  const sec = props.sections.find((item) => item.id === sectionId)
  if (!sec) {
    displayedDocs.value = []
    return
  }
  docsError.value = ''
  const allKey = buildCacheKey(sec.id, '')
  const cached = sectionDocsCache.get(allKey)
  if (cached) {
    docsLoading.value = false
    displayedDocs.value = cached
    return
  }
  displayedDocs.value = sec.featuredDocs ?? []
  sectionDocsCache.set(allKey, displayedDocs.value)
}

/**
 * 按二级子分组加载并缓存精选文章列表，空串表示恢复展示当前专题全部精选。
 *
 * @param subGroupId 目标二级子分组 ID
 * @returns 异步加载完成后的 Promise
 */
async function selectSubGroup(subGroupId: string): Promise<void> {
  const sec = activeSection.value
  if (!sec) return
  activeSubGroupId.value = subGroupId
  docsError.value = ''

  const cacheKey = buildCacheKey(sec.id, subGroupId)
  const cached = sectionDocsCache.get(cacheKey)
  if (cached) {
    docsReqSeq += 1
    docsLoading.value = false
    displayedDocs.value = cached
    return
  }

  const seq = ++docsReqSeq
  docsLoading.value = true
  try {
    const docs = await getHomeSectionDocs({
      sectionId: sec.id,
      ...(subGroupId ? { subGroupId } : {}),
      limit: SECTION_DOCS_LIMIT,
    })
    if (seq !== docsReqSeq) return
    const safeDocs = Array.isArray(docs) ? docs : []
    sectionDocsCache.set(cacheKey, safeDocs)
    displayedDocs.value = safeDocs
  } catch {
    if (seq !== docsReqSeq) return
    docsError.value = '加载分类文章失败，请稍后重试'
  } finally {
    if (seq === docsReqSeq) {
      docsLoading.value = false
    }
  }
}

/**
 * 拉取当前登录站长的全站阅读进度汇总及最近阅读记录。
 *
 * @returns 异步请求完成后的 Promise
 */
async function fetchProgressSummary(): Promise<void> {
  if (!authStore.isAuthenticated) {
    progressSummary.value = null
    progressError.value = ''
    progressLoading.value = false
    return
  }

  const seq = ++progressReqSeq
  progressLoading.value = true
  progressError.value = ''
  try {
    const data = await getReadProgressSummary()
    if (seq !== progressReqSeq) return
    progressSummary.value = data
  } catch {
    if (seq !== progressReqSeq) return
    progressError.value = '进度加载失败'
  } finally {
    if (seq === progressReqSeq) {
      progressLoading.value = false
    }
  }
}

watch(
  () => props.sections,
  (nextSections) => {
    sectionDocsCache.clear()
    docsReqSeq += 1
    docsLoading.value = false
    docsError.value = ''

    for (const sec of nextSections) {
      sectionDocsCache.set(buildCacheKey(sec.id, ''), sec.featuredDocs ?? [])
    }

    if (!nextSections.length) {
      activeSectionId.value = ''
      activeSubGroupId.value = ''
      displayedDocs.value = []
      return
    }

    const stillExists = nextSections.some((sec) => sec.id === activeSectionId.value)
    const targetSec = stillExists
      ? nextSections.find((sec) => sec.id === activeSectionId.value)!
      : nextSections[0]!
    activeSectionId.value = targetSec.id
    activeSubGroupId.value = ''
    displayedDocs.value = targetSec.featuredDocs ?? []
  },
  { immediate: true },
)

watch(
  () => authStore.isAuthenticated,
  () => {
    void fetchProgressSummary()
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  clearHoverSwitchTimer()
})
</script>

<template>
  <section class="hsp-root" aria-label="专题导览与阅读进度">
    <!-- 首次无专题时的精简双栏引导骨架 -->
    <div
      v-if="sections.length === 0"
      class="grid grid-cols-1 items-stretch gap-5 lg:grid-cols-[minmax(0,1fr)_300px]"
    >
      <div class="hsp-split-shell hsp-empty-welcome">
        <div class="flex max-w-[560px] flex-col justify-center">
          <div class="mb-4 inline-flex w-fit items-center gap-2 rounded-full bg-subtle px-3 py-1 text-[12px] text-ink-muted ring-1 ring-inset ring-[var(--zg-border-subtle)]">
            <span class="font-medium text-ink-primary">{{ site.ownerNickname }}</span>
            <span class="opacity-40">·</span>
            <span class="zg-tabular font-mono text-[11.5px]">{{ totalPublishedDocs }} 篇已发布笔记</span>
          </div>
          <h2 class="text-[clamp(1.5rem,2.6vw,2rem)] font-bold leading-[1.22] tracking-[-0.03em] text-ink-primary [text-wrap:balance]">
            {{ site.title }}
          </h2>
          <p class="mt-2.5 max-w-[54ch] text-[14.5px] leading-[1.72] text-ink-secondary">
            {{ site.tagline || '记录思考、工程实践与系统设计笔记。' }}
          </p>
          <div class="mt-6 flex flex-wrap items-center gap-3">
            <RouterLink
              :to="startReadTarget"
              class="hsp-primary-btn"
            >
              <BookOpen :size="15" />
              开始阅读
              <ArrowRight :size="14" />
            </RouterLink>
            <button
              v-if="authStore.isAuthenticated"
              type="button"
              :disabled="creatingNote"
              class="hsp-secondary-btn"
              @click="emit('create-note')"
            >
              <FilePlus2 :size="14.5" />
              新建笔记
            </button>
          </div>
        </div>
      </div>

      <!-- 右侧：签名进度或品牌卡 -->
      <aside class="hsp-jewel-card" aria-label="阅读进度">
        <template v-if="authStore.isAuthenticated">
          <header class="hsp-progress-head">
            <div class="flex min-w-0 items-center gap-2.5">
              <span class="hsp-avatar">
                <img
                  v-if="authStore.user?.avatarUrl || site.ownerAvatarUrl"
                  :src="authStore.user?.avatarUrl || site.ownerAvatarUrl"
                  :alt="authStore.user?.nickname || site.ownerNickname"
                  class="h-full w-full object-cover"
                />
                <template v-else>{{ userAvatarInitial }}</template>
              </span>
              <div class="min-w-0">
                <div class="truncate text-[13.5px] font-semibold leading-tight text-ink-primary">
                  {{ authStore.user?.nickname || site.ownerNickname }}
                </div>
                <div class="mt-0.5 text-[11px] text-ink-faint">阅读进度</div>
              </div>
            </div>
            <button
              type="button"
              :disabled="creatingNote"
              class="hsp-new-note-btn"
              title="写一篇新笔记"
              @click="emit('create-note')"
            >
              <FilePlus2 :size="13" />
              <span>写笔记</span>
            </button>
          </header>

          <div v-if="progressLoading && !progressSummary" class="space-y-3 p-5">
            <div class="h-14 rounded-xl bg-muted animate-pulse" />
            <div class="h-10 rounded-xl bg-muted animate-pulse" />
          </div>

          <div v-else-if="progressSummary" class="flex flex-1 flex-col justify-between gap-4 px-5 pb-5 pt-2">
            <div class="hsp-ring-hero">
              <div class="hsp-ring-wrap" :aria-label="`总体阅读进度 ${clampedOverallPercent}%`">
                <svg width="46" height="46" viewBox="0 0 46 46" class="hsp-ring-svg" aria-hidden="true">
                  <defs>
                    <linearGradient id="hsp-ring-grad-empty" x1="0%" y1="0%" x2="100%" y2="100%">
                      <stop offset="0%" class="hsp-ring-stop-1" />
                      <stop offset="50%" class="hsp-ring-stop-2" />
                      <stop offset="100%" class="hsp-ring-stop-3" />
                    </linearGradient>
                  </defs>
                  <circle cx="23" cy="23" :r="RING_RADIUS" class="hsp-ring-track" />
                  <circle
                    cx="23"
                    cy="23"
                    :r="RING_RADIUS"
                    class="hsp-ring-fill"
                    stroke="url(#hsp-ring-grad-empty)"
                    :stroke-dasharray="RING_CIRCUMFERENCE"
                    :stroke-dashoffset="ringDashOffset"
                  />
                </svg>
                <span class="hsp-ring-value zg-tabular">{{ clampedOverallPercent }}</span>
              </div>
              <div class="min-w-0 flex-1">
                <div class="text-[14px] font-bold tracking-[-0.02em] text-ink-primary zg-tabular">
                  {{ clampedOverallPercent }}%
                  <span class="ml-1 text-[12px] font-normal text-ink-muted">总进度</span>
                </div>
                <div class="mt-0.5 text-[12px] text-ink-secondary zg-tabular">
                  已读 <strong class="font-semibold text-ink-primary">{{ progressSummary.readDocCount }}</strong> / {{ progressSummary.totalDocCount }} 篇
                </div>
                <div class="mt-0.5 text-[11px] text-ink-faint zg-tabular">
                  已读完 {{ progressSummary.completedDocCount }} 篇
                </div>
              </div>
            </div>

            <div v-if="recentReadItems.length > 0" class="space-y-1">
              <div class="px-2 pb-1 text-[11px] font-semibold text-ink-faint">最近阅读</div>
              <RouterLink
                v-for="item in recentReadItems"
                :key="item.docId"
                :to="getResumeTarget(item)"
                class="hsp-recent-row group"
                :style="getHueStyle(item.sectionTitle || item.title)"
              >
                <div class="hsp-recent-title truncate text-[12.5px] font-medium text-ink-primary transition-colors">
                  {{ item.title }}
                </div>
                <div class="mt-0.5 flex items-center justify-between gap-2 text-[11px]">
                  <span class="flex min-w-0 items-center gap-1.5 text-ink-faint">
                    <span class="hsp-recent-dot" aria-hidden="true" />
                    <span class="truncate">{{ item.sectionTitle || '未分组' }}</span>
                  </span>
                  <span class="hsp-recent-pct zg-tabular inline-flex shrink-0 items-center gap-0.5 font-mono text-[10.5px] font-medium">
                    {{ Math.round(item.progressPercent) }}% · 继续
                    <ArrowRight :size="10" class="transition-transform group-hover:translate-x-0.5" />
                  </span>
                </div>
              </RouterLink>
            </div>

            <div v-else class="flex flex-1 flex-col items-center justify-center rounded-xl bg-subtle px-4 py-5 text-center">
              <p class="text-[12px] text-ink-muted">阅读任意文章后自动记录进度</p>
              <RouterLink
                :to="startReadTarget"
                class="mt-2 inline-flex items-center gap-1 text-[12px] font-medium text-accent-text hover:text-accent-hover"
              >
                开始阅读第一篇
                <ArrowRight :size="12" />
              </RouterLink>
            </div>
          </div>
        </template>

        <template v-else>
          <div class="hsp-guest-card">
            <RouterLink
              to="/"
              class="hsp-guest-brand cursor-pointer transition-transform duration-150 hover:scale-105"
              aria-label="返回首页"
              title="返回首页"
              @click="handleBrandClick"
            >
              <BrandMark :size="30" />
            </RouterLink>
            <h2 class="mt-4 text-[17.5px] font-bold tracking-[-0.025em] text-ink-primary">
              {{ site.title }}
            </h2>
            <p class="mt-1.5 line-clamp-3 text-[12.5px] leading-[1.65] text-ink-muted">
              {{ site.tagline || '记录思考、工程实践与系统设计笔记。' }}
            </p>
            <div class="zg-tabular mt-4 inline-flex items-center gap-2 rounded-full bg-subtle px-3 py-1 font-mono text-[11.5px] text-ink-muted ring-1 ring-inset ring-[var(--zg-border-subtle)]">
              <span>{{ totalPublishedDocs }} 篇已发布</span>
            </div>
            <RouterLink
              to="/login?redirect=/"
              class="hsp-login-cta mt-5"
            >
              <LogIn :size="14" />
              登录查看进度
            </RouterLink>
            <RouterLink
              :to="startReadTarget"
              class="group mt-3 inline-flex items-center gap-1 text-[12.5px] font-medium text-accent-text transition-colors hover:text-accent-hover"
            >
              立刻开始阅读
              <ArrowRight :size="12" class="transition-transform group-hover:translate-x-0.5" />
            </RouterLink>
          </div>
        </template>
      </aside>
    </div>

    <!-- 完整雕塑感专题 Bento（左+中一体化分割容器 + 右签名进度/品牌卡） -->
    <div
      v-else
      class="grid grid-cols-1 items-stretch gap-5 lg:grid-cols-[minmax(0,1fr)_300px]"
    >
      <!-- 左 + 中：一体化分割架构容器 -->
      <div class="hsp-split-shell">
        <div class="grid h-full grid-cols-1 md:grid-cols-[240px_minmax(0,1fr)]">
          <!-- 左导轨：一级专题目录 -->
          <nav class="hsp-rail" aria-label="一级专题菜单">
            <header class="hsp-rail-head">
              <div class="flex min-w-0 items-center gap-2">
                <FolderTree :size="14" :stroke-width="2" class="shrink-0 text-accent-text" />
                <h2 class="text-[12.5px] font-semibold tracking-[-0.01em] text-ink-primary">专题目录</h2>
              </div>
              <span class="zg-tabular rounded-full bg-muted px-2 py-0.5 font-mono text-[10.5px] font-medium text-ink-muted">
                {{ sections.length }}
              </span>
            </header>

            <ul class="hsp-menu-list" @mouseleave="clearHoverSwitchTimer">
              <li v-for="section in sections" :key="section.id">
                <button
                  type="button"
                  class="hsp-menu-item"
                  :style="getHueStyle(section.title)"
                  :class="{ 'is-active': activeSection?.id === section.id }"
                  @mouseenter="scheduleSectionHover(section.id)"
                  @click="selectSection(section.id)"
                >
                  <span class="hsp-menu-dot" aria-hidden="true" />
                  <span class="min-w-0 flex-1 text-left">
                    <span class="hsp-menu-title">{{ section.title }}</span>
                    <span v-if="section.subPreview" class="hsp-menu-preview">
                      {{ section.subPreview }}
                    </span>
                    <span v-else class="hsp-menu-preview zg-tabular">
                      {{ section.docCount }} 篇笔记
                    </span>
                  </span>
                  <ChevronRight
                    :size="13.5"
                    :stroke-width="2.1"
                    class="hsp-menu-chevron"
                  />
                </button>
              </li>
            </ul>
          </nav>

          <!-- 中舞台：专题标题 + 子分类筛选 + 无框精选文章瓦片 -->
          <div
            v-if="activeSection"
            class="hsp-stage"
            :style="getHueStyle(activeSection.title)"
          >
            <header class="hsp-stage-head">
              <div class="flex min-w-0 flex-wrap items-center gap-2.5">
                <h2 class="truncate text-[20px] font-bold leading-[1.25] tracking-[-0.025em] text-ink-primary">
                  {{ activeSection.title }}
                </h2>
                <span class="hsp-stage-count zg-tabular shrink-0 rounded-full px-2.5 py-0.5 font-mono text-[11px] font-medium">
                  {{ activeSection.docCount }} 篇
                </span>
              </div>

              <RouterLink
                :to="getSectionEnterTarget(activeSection)"
                class="hsp-stage-enter group inline-flex shrink-0 items-center gap-1 text-[12.5px] font-medium transition-colors"
              >
                进入完整目录
                <ArrowRight :size="13" class="transition-transform group-hover:translate-x-0.5" />
              </RouterLink>
            </header>

            <!-- 二级子分类低噪点 Pills -->
            <div
              v-if="activeSection.subGroups.length > 0"
              class="flex flex-wrap items-center gap-1.5 pb-4"
              role="tablist"
              :aria-label="`${activeSection.title} 子分类筛选`"
            >
              <button
                type="button"
                role="tab"
                :aria-selected="activeSubGroupId === ''"
                class="hsp-sub-pill"
                :class="{ 'is-active': activeSubGroupId === '' }"
                @click="selectSubGroup('')"
              >
                全部
              </button>
              <button
                v-for="sub in activeSection.subGroups"
                :key="sub.id"
                type="button"
                role="tab"
                :aria-selected="activeSubGroupId === sub.id"
                class="hsp-sub-pill"
                :class="{ 'is-active': activeSubGroupId === sub.id }"
                :title="`${sub.title}（${sub.docCount} 篇）`"
                @click="selectSubGroup(sub.id)"
              >
                {{ sub.title }}
              </button>
            </div>

            <div class="flex flex-1 flex-col border-t border-line-subtle pt-4">
              <!-- 错误态 -->
              <div
                v-if="docsError && !docsLoading"
                class="flex flex-1 flex-col items-center justify-center rounded-xl bg-subtle px-4 py-8 text-center"
              >
                <p class="text-[12.5px] text-ink-muted">{{ docsError }}</p>
                <button
                  type="button"
                  class="mt-3 inline-flex h-8 items-center gap-1.5 rounded-control border border-line bg-elevated px-3 text-[12px] font-medium text-ink-secondary cursor-pointer shadow-soft hover:border-line-strong hover:text-ink-primary"
                  @click="selectSubGroup(activeSubGroupId)"
                >
                  <RotateCcw :size="12" />
                  重试
                </button>
              </div>

              <!-- 骨架加载 -->
              <div
                v-else-if="docsLoading && displayedDocs.length === 0"
                class="grid grid-cols-1 gap-2.5 sm:grid-cols-2"
              >
                <div
                  v-for="n in 4"
                  :key="n"
                  class="h-[78px] rounded-[12px] bg-subtle animate-pulse"
                />
              </div>

              <!-- 2 列无框笔记瓦片（静止时零嵌套边框，悬浮柔和绽放） -->
              <div
                v-else-if="displayedDocs.length > 0"
                class="grid grid-cols-1 gap-2.5 sm:grid-cols-2 transition-opacity duration-150"
                :class="{ 'opacity-60 pointer-events-none': docsLoading }"
              >
                <RouterLink
                  v-for="doc in displayedDocs.slice(0, SECTION_DOCS_LIMIT)"
                  :key="doc.id"
                  :to="`/notes/${encodeURIComponent(doc.slug)}`"
                  class="hsp-doc-tile group"
                  :style="getHueStyle(doc.subGroupTitle || doc.category || doc.title)"
                >
                  <span class="hsp-doc-badge">
                    {{ getMonogram(doc) }}
                  </span>
                  <div class="min-w-0 flex-1">
                    <h3 class="hsp-doc-title truncate text-[14px] font-semibold leading-[1.35] tracking-[-0.015em] text-ink-primary transition-colors">
                      {{ doc.title }}
                    </h3>
                    <p class="mt-0.5 truncate text-[12.25px] leading-[1.45] text-ink-muted">
                      {{ doc.excerpt || '点击阅读完整笔记内容' }}
                    </p>
                    <div class="mt-1.5 flex items-center gap-2 text-[11px] text-ink-faint">
                      <span
                        v-if="doc.subGroupTitle"
                        class="hsp-doc-sub-pill max-w-[112px] truncate rounded-md px-1.5 py-0.5 text-[10.5px] font-medium"
                      >
                        {{ doc.subGroupTitle }}
                      </span>
                      <span class="zg-tabular shrink-0 font-mono text-[10.5px]">
                        {{ formatWordCount(doc.wordCount) }}
                      </span>
                    </div>
                  </div>
                </RouterLink>
              </div>

              <!-- 空子分类 -->
              <div
                v-else
                class="flex flex-1 flex-col items-center justify-center rounded-xl bg-subtle/70 px-4 py-10 text-center"
              >
                <FileText :size="18" class="text-ink-faint opacity-75" />
                <p class="mt-2 text-[12.5px] text-ink-muted">该分类下暂无已发布文章</p>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- 右卡：签名学习进度 / 品牌卡 -->
      <aside class="hsp-jewel-card" aria-label="阅读进度">
        <!-- 已登录状态 -->
        <template v-if="authStore.isAuthenticated">
          <header class="hsp-progress-head">
            <div class="flex min-w-0 items-center gap-2.5">
              <span class="hsp-avatar">
                <img
                  v-if="authStore.user?.avatarUrl || site.ownerAvatarUrl"
                  :src="authStore.user?.avatarUrl || site.ownerAvatarUrl"
                  :alt="authStore.user?.nickname || site.ownerNickname"
                  class="h-full w-full object-cover"
                />
                <template v-else>{{ userAvatarInitial }}</template>
              </span>
              <div class="min-w-0">
                <div class="truncate text-[13.5px] font-semibold leading-tight text-ink-primary">
                  {{ authStore.user?.nickname || site.ownerNickname }}
                </div>
                <div class="mt-0.5 text-[11px] text-ink-faint">阅读进度</div>
              </div>
            </div>

            <button
              type="button"
              :disabled="creatingNote"
              class="hsp-new-note-btn"
              title="写一篇新笔记"
              @click="emit('create-note')"
            >
              <FilePlus2 :size="13" />
              <span>写笔记</span>
            </button>
          </header>

          <!-- 进度加载骨架 -->
          <div v-if="progressLoading && !progressSummary" class="space-y-3 p-5">
            <div class="h-14 rounded-xl bg-muted animate-pulse" />
            <div class="h-7 rounded-lg bg-muted animate-pulse" />
            <div class="h-12 rounded-xl bg-muted animate-pulse" />
          </div>

          <!-- 进度错误态 -->
          <div
            v-else-if="progressError && !progressSummary"
            class="flex flex-1 flex-col items-center justify-center p-5 text-center"
          >
            <p class="text-[12.5px] text-ink-muted">{{ progressError }}</p>
            <button
              type="button"
              class="mt-3 inline-flex h-7 items-center gap-1 rounded-control border border-line bg-elevated px-2.5 text-[11.5px] font-medium text-ink-secondary cursor-pointer shadow-soft hover:border-line-strong hover:text-ink-primary"
              @click="fetchProgressSummary"
            >
              <RotateCcw :size="11.5" />
              重新获取
            </button>
          </div>

          <!-- 进度内容 -->
          <div v-else-if="progressSummary" class="flex flex-1 flex-col gap-3.5 px-4 pb-4 pt-1">
            <!-- 极简 SVG 圆环 + 清晰统计 -->
            <div class="hsp-ring-hero">
              <div class="hsp-ring-wrap" :aria-label="`总体阅读进度 ${clampedOverallPercent}%`">
                <svg width="46" height="46" viewBox="0 0 46 46" class="hsp-ring-svg" aria-hidden="true">
                  <defs>
                    <linearGradient id="hsp-ring-grad-main" x1="0%" y1="0%" x2="100%" y2="100%">
                      <stop offset="0%" class="hsp-ring-stop-1" />
                      <stop offset="50%" class="hsp-ring-stop-2" />
                      <stop offset="100%" class="hsp-ring-stop-3" />
                    </linearGradient>
                  </defs>
                  <circle cx="23" cy="23" :r="RING_RADIUS" class="hsp-ring-track" />
                  <circle
                    cx="23"
                    cy="23"
                    :r="RING_RADIUS"
                    class="hsp-ring-fill"
                    stroke="url(#hsp-ring-grad-main)"
                    :stroke-dasharray="RING_CIRCUMFERENCE"
                    :stroke-dashoffset="ringDashOffset"
                  />
                </svg>
                <span class="hsp-ring-value zg-tabular">{{ clampedOverallPercent }}</span>
              </div>

              <div class="min-w-0 flex-1">
                <div class="zg-tabular flex items-baseline gap-1.5">
                  <span class="text-[18px] font-bold leading-none tracking-[-0.03em] text-ink-primary">
                    {{ clampedOverallPercent }}%
                  </span>
                  <span class="text-[11.5px] text-ink-faint">总体进度</span>
                </div>
                <div class="zg-tabular mt-1.5 text-[12px] text-ink-secondary">
                  已读 <strong class="font-semibold text-ink-primary">{{ progressSummary.readDocCount }}</strong> / {{ progressSummary.totalDocCount }} 篇
                </div>
                <div class="zg-tabular mt-0.5 text-[11px] text-ink-faint">
                  已读完 {{ progressSummary.completedDocCount }} 篇 · {{ totalPublishedDocs }} 篇公开
                </div>
              </div>
            </div>

            <!-- 活跃专题进度（最多 2 项） -->
            <div v-if="topSectionProgress.length > 0" class="space-y-1.5 px-1">
              <RouterLink
                v-for="sec in topSectionProgress"
                :key="sec.sectionId"
                :to="sec.firstDocSlug ? `/notes/${encodeURIComponent(sec.firstDocSlug)}` : '/notes'"
                class="block rounded-lg px-2 py-1.5 transition-colors hover:bg-[var(--zg-bg-hover)]"
                :style="getHueStyle(sec.sectionTitle)"
              >
                <div class="flex items-center justify-between gap-2 text-[11.5px]">
                  <span class="flex min-w-0 items-center gap-1.5">
                    <span class="hsp-progress-dot" aria-hidden="true" />
                    <span class="truncate font-medium text-ink-secondary">{{ sec.sectionTitle }}</span>
                  </span>
                  <span class="zg-tabular shrink-0 font-mono text-[10.5px] text-ink-faint">
                    {{ sec.readCount }}/{{ sec.totalCount }}
                  </span>
                </div>
                <div class="hsp-bar-track is-thin mt-1.5">
                  <div
                    class="hsp-bar-fill"
                    :style="{ width: `${Math.max(0, Math.min(100, Math.round(sec.percent)))}%` }"
                  />
                </div>
              </RouterLink>
            </div>

            <!-- 最近阅读 -->
            <div v-if="recentReadItems.length > 0" class="mt-auto space-y-0.5 border-t border-line-subtle pt-3">
              <div class="px-2 pb-1 text-[11px] font-semibold text-ink-faint">最近阅读</div>
              <RouterLink
                v-for="item in recentReadItems"
                :key="item.docId"
                :to="getResumeTarget(item)"
                class="hsp-recent-row group"
                :style="getHueStyle(item.sectionTitle || item.title)"
              >
                <div class="hsp-recent-title truncate text-[12.5px] font-medium leading-[1.35] text-ink-primary transition-colors">
                  {{ item.title }}
                </div>
                <div class="mt-0.5 flex items-center justify-between gap-1.5 text-[11px]">
                  <span class="flex min-w-0 items-center gap-1.5 text-ink-faint">
                    <span class="hsp-recent-dot" aria-hidden="true" />
                    <span class="truncate">{{ item.sectionTitle || '未分组' }}</span>
                  </span>
                  <span class="hsp-recent-pct zg-tabular inline-flex shrink-0 items-center gap-0.5 font-mono text-[10.5px] font-medium">
                    {{ Math.round(item.progressPercent) }}% · 继续
                    <ArrowRight :size="10" class="transition-transform group-hover:translate-x-0.5" />
                  </span>
                </div>
              </RouterLink>
            </div>

            <!-- 尚无阅读记录时的鼓励空态 -->
            <div
              v-else
              class="mt-auto flex flex-col items-center justify-center rounded-xl bg-subtle px-3 py-5 text-center"
            >
              <BookOpen :size="17" class="text-accent-text opacity-85" />
              <p class="mt-2 text-[12.5px] font-medium text-ink-primary">还没有阅读记录</p>
              <p class="mt-0.5 text-[11.5px] leading-[1.5] text-ink-muted">
                打开任意笔记后自动同步进度与锚点
              </p>
              <RouterLink
                :to="startReadTarget"
                class="mt-3 inline-flex h-7 items-center gap-1 rounded-control bg-accent-soft px-3 text-[12px] font-medium text-accent-text transition-colors hover:bg-[var(--zg-accent-soft-hover)]"
              >
                开始阅读第一篇
                <ArrowRight :size="11.5" />
              </RouterLink>
            </div>
          </div>
        </template>

        <!-- 未登录状态：高质感品牌导览卡 -->
        <template v-else>
          <div class="hsp-guest-card">
            <RouterLink
              to="/"
              class="hsp-guest-brand cursor-pointer transition-transform duration-150 hover:scale-105"
              aria-label="返回首页"
              title="返回首页"
              @click="handleBrandClick"
            >
              <BrandMark :size="30" />
            </RouterLink>
            <h2 class="mt-4 text-[17.5px] font-bold tracking-[-0.025em] text-ink-primary">
              {{ site.title }}
            </h2>
            <p class="mt-1.5 line-clamp-3 text-[12.5px] leading-[1.65] text-ink-muted">
              {{ site.tagline || '记录思考、工程实践与系统设计笔记。' }}
            </p>

            <div class="zg-tabular mt-4 inline-flex items-center gap-2 rounded-full bg-subtle px-3 py-1 font-mono text-[11.5px] text-ink-muted ring-1 ring-inset ring-[var(--zg-border-subtle)]">
              <span>{{ totalPublishedDocs }} 篇笔记</span>
              <span class="opacity-40">·</span>
              <span>{{ sections.length }} 个专题</span>
            </div>

            <RouterLink
              to="/login?redirect=/"
              class="hsp-login-cta mt-5"
            >
              <LogIn :size="14" />
              登录查看进度
            </RouterLink>

            <RouterLink
              :to="startReadTarget"
              class="group mt-3 inline-flex items-center gap-1 text-[12.5px] font-medium text-accent-text transition-colors hover:text-accent-hover"
            >
              立刻开始阅读
              <ArrowRight :size="12.5" class="transition-transform group-hover:translate-x-0.5" />
            </RouterLink>
          </div>
        </template>
      </aside>
    </div>
  </section>
</template>

<style scoped>
.hsp-split-shell {
  min-width: 0;
  border-radius: 18px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-showcase), var(--zg-specular-top);
  overflow: hidden;
  transition: var(--zg-theme-transition);
}

.hsp-jewel-card {
  display: flex;
  flex-direction: column;
  min-width: 0;
  border-radius: 18px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-showcase), var(--zg-specular-top);
  overflow: hidden;
  transition: var(--zg-theme-transition);
}

.hsp-empty-welcome {
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: 32px 34px;
  background-image: var(--zg-hero-glow);
}

.hsp-primary-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 16px;
  border-radius: 9px;
  background-color: var(--zg-accent);
  color: var(--zg-text-on-accent);
  font-size: 13.5px;
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(13, 148, 136, 0.2), 0 6px 16px -8px rgba(13, 148, 136, 0.45),
    inset 0 1px 0 rgba(255, 255, 255, 0.22);
  transition:
    transform 150ms var(--zg-ease),
    background-color 150ms var(--zg-ease),
    box-shadow 150ms var(--zg-ease);
}

.hsp-primary-btn:hover {
  background-color: var(--zg-accent-hover);
  transform: translateY(-1px);
}

.hsp-secondary-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 15px;
  border-radius: 9px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-primary);
  font-size: 13px;
  font-weight: 560;
  cursor: pointer;
  box-shadow: var(--zg-shadow-soft), var(--zg-specular-top);
  transition:
    border-color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.hsp-secondary-btn:hover:not(:disabled) {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.hsp-secondary-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

/* 左导轨：一级专题目录 */
.hsp-rail {
  display: flex;
  flex-direction: column;
  padding: 12px;
  background-color: var(--zg-bg-subtle);
  border-bottom: 1px solid var(--zg-border-subtle);
}

@media (min-width: 768px) {
  .hsp-rail {
    border-bottom: 0;
    border-right: 1px solid var(--zg-border-subtle);
  }
}

.hsp-rail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 4px 8px 10px;
  margin-bottom: 6px;
  border-bottom: 1px solid var(--zg-border-subtle);
  flex-shrink: 0;
}

.hsp-menu-list {
  display: flex;
  flex-direction: column;
  gap: 3px;
  margin: 0;
  padding: 0;
  list-style: none;
  flex: 1;
  max-height: 224px;
  overflow-y: auto;
}

@media (min-width: 768px) {
  .hsp-menu-list {
    max-height: 396px;
  }
}

.hsp-menu-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 9px;
  width: 100%;
  padding: 9px 10px 9px 11px;
  border: 1px solid transparent;
  border-radius: 10px;
  background: transparent;
  color: var(--zg-text-secondary);
  text-align: left;
  cursor: pointer;
  transition:
    background-color 140ms var(--zg-ease),
    border-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease),
    box-shadow 140ms var(--zg-ease);
}

.hsp-menu-dot {
  width: 7px;
  height: 7px;
  border-radius: 999px;
  background-color: var(--zg-item-solid, var(--zg-accent));
  flex-shrink: 0;
  opacity: 0.85;
  transition:
    opacity 140ms var(--zg-ease),
    transform 140ms var(--zg-ease),
    box-shadow 140ms var(--zg-ease);
}

.hsp-menu-item:hover:not(.is-active) {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.hsp-menu-item:hover .hsp-menu-dot {
  opacity: 1;
  transform: scale(1.1);
}

.hsp-menu-item:focus-visible {
  outline: 2px solid var(--zg-item-solid, var(--zg-accent));
  outline-offset: -2px;
}

.hsp-menu-item.is-active {
  border-color: var(--zg-item-border, var(--zg-border-default));
  background-color: var(--zg-item-bg, var(--zg-bg-elevated));
  color: var(--zg-item-text, var(--zg-accent-text));
  box-shadow: var(--zg-shadow-soft), var(--zg-specular-top);
}

.hsp-menu-item.is-active .hsp-menu-dot {
  opacity: 1;
  transform: scale(1.1);
  box-shadow: 0 0 0 3px var(--zg-item-bg-hover, var(--zg-accent-soft));
}

.hsp-menu-title {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13.5px;
  font-weight: 600;
  line-height: 1.3;
  letter-spacing: -0.01em;
  color: var(--zg-text-primary);
  transition: color 140ms var(--zg-ease);
}

.hsp-menu-item.is-active .hsp-menu-title {
  color: var(--zg-item-text, var(--zg-accent-text));
  font-weight: 650;
}

.hsp-menu-preview {
  display: block;
  margin-top: 2px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 11.25px;
  line-height: 1.35;
  color: var(--zg-text-faint);
}

.hsp-menu-chevron {
  flex-shrink: 0;
  color: var(--zg-item-text, var(--zg-accent-text));
  opacity: 0;
  transform: translateX(-3px);
  transition: opacity 150ms var(--zg-ease), transform 150ms var(--zg-ease);
}

.hsp-menu-item:hover .hsp-menu-chevron {
  opacity: 0.45;
  transform: translateX(0);
}

.hsp-menu-item.is-active .hsp-menu-chevron {
  opacity: 1;
  transform: translateX(0);
}

/* 中舞台：专题详情与无框瓦片 */
.hsp-stage {
  display: flex;
  flex-direction: column;
  min-width: 0;
  padding: 20px;
  background-color: var(--zg-bg-elevated);
}

@media (min-width: 640px) {
  .hsp-stage {
    padding: 24px 26px;
  }
}

.hsp-stage-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px 16px;
  padding-bottom: 14px;
}

.hsp-stage-count {
  border: 1px solid var(--zg-item-border, var(--zg-border-default));
  background-color: var(--zg-item-bg, var(--zg-bg-muted));
  color: var(--zg-item-text, var(--zg-text-muted));
}

.hsp-stage-enter {
  color: var(--zg-item-text, var(--zg-accent-text));
}

.hsp-stage-enter:hover {
  color: var(--zg-item-solid, var(--zg-accent-hover));
}

.hsp-sub-pill {
  display: inline-flex;
  align-items: center;
  height: 27px;
  padding: 0 11px;
  border-radius: 999px;
  border: 1px solid transparent;
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-secondary);
  font-size: 12px;
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition:
    border-color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease),
    box-shadow 140ms var(--zg-ease);
}

.hsp-sub-pill:hover {
  border-color: var(--zg-item-border, var(--zg-accent-border));
  background-color: var(--zg-item-bg, var(--zg-accent-soft));
  color: var(--zg-item-text, var(--zg-accent-text));
}

.hsp-sub-pill.is-active {
  border-color: var(--zg-item-solid, var(--zg-accent));
  background-color: var(--zg-item-solid, var(--zg-accent));
  color: var(--zg-item-on-solid, var(--zg-text-on-accent));
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.08), 0 4px 12px -4px var(--zg-item-border, var(--zg-accent-border));
}

/* 无边框嵌套的柔和瓦片（静止通透，悬停浮现） */
.hsp-doc-tile {
  display: flex;
  align-items: flex-start;
  gap: 13px;
  padding: 12px;
  border-radius: 12px;
  border: 1px solid transparent;
  background-color: transparent;
  transition:
    border-color 150ms var(--zg-ease),
    background-color 150ms var(--zg-ease),
    box-shadow 150ms var(--zg-ease),
    transform 150ms var(--zg-ease);
}

.hsp-doc-tile:hover {
  border-color: var(--zg-item-border, var(--zg-border-default));
  background-color: var(--zg-bg-subtle);
  box-shadow: var(--zg-shadow-soft);
  transform: translateY(-1px);
}

.hsp-doc-tile:hover .hsp-doc-title {
  color: var(--zg-item-text, var(--zg-accent-text));
}

.hsp-doc-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 10px;
  border: 1px solid var(--zg-item-border, var(--zg-border-subtle));
  background-color: var(--zg-item-bg, var(--zg-callout-tip-bg));
  color: var(--zg-item-text, var(--zg-callout-tip-title));
  flex-shrink: 0;
  font-size: 15px;
  font-weight: 700;
  letter-spacing: -0.02em;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.45);
}

.dark .hsp-doc-badge {
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.08);
}

.hsp-doc-sub-pill {
  background-color: var(--zg-item-bg, var(--zg-bg-muted));
  color: var(--zg-item-text, var(--zg-text-secondary));
}

/* 右卡：签名进度 / 品牌卡 */
.hsp-progress-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 16px 16px 14px;
  background: linear-gradient(180deg, var(--zg-accent-soft) 0%, transparent 100%);
  flex-shrink: 0;
}

.hsp-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 999px;
  border: 1px solid var(--zg-accent-border);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-accent-text);
  font-size: 13.5px;
  font-weight: 700;
  overflow: hidden;
  flex-shrink: 0;
  box-shadow: var(--zg-shadow-soft);
}

.hsp-new-note-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 27px;
  padding: 0 9px;
  border-radius: 8px;
  border: 1px solid var(--zg-accent-border);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-accent-text);
  font-size: 11.5px;
  font-weight: 590;
  cursor: pointer;
  white-space: nowrap;
  flex-shrink: 0;
  box-shadow: var(--zg-shadow-soft);
  transition: background-color 130ms var(--zg-ease), border-color 130ms var(--zg-ease);
}

.hsp-new-note-btn:hover:not(:disabled) {
  border-color: var(--zg-accent);
  background-color: var(--zg-accent-soft);
}

.hsp-new-note-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.hsp-ring-hero {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 6px 4px 14px;
  border-bottom: 1px solid var(--zg-border-subtle);
}

.hsp-ring-wrap {
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 46px;
  height: 46px;
  flex-shrink: 0;
}

.hsp-ring-svg {
  transform: rotate(-90deg);
}

.hsp-ring-track {
  fill: none;
  stroke: var(--zg-bg-muted);
  stroke-width: 3.75;
}

.hsp-ring-stop-1 {
  stop-color: #0d9488;
}

.hsp-ring-stop-2 {
  stop-color: #0891b2;
}

.hsp-ring-stop-3 {
  stop-color: #4f46e5;
}

.dark .hsp-ring-stop-1 {
  stop-color: #2dd4bf;
}

.dark .hsp-ring-stop-2 {
  stop-color: #38bdf8;
}

.dark .hsp-ring-stop-3 {
  stop-color: #818cf8;
}

.hsp-ring-fill {
  fill: none;
  stroke-width: 3.75;
  stroke-linecap: round;
  transition: stroke-dashoffset 480ms var(--zg-ease);
}

.hsp-ring-value {
  position: absolute;
  font-family: var(--zg-font-mono);
  font-size: 11px;
  font-weight: 700;
  color: var(--zg-text-primary);
  line-height: 1;
}

.hsp-progress-dot {
  width: 6px;
  height: 6px;
  border-radius: 999px;
  background-color: var(--zg-item-solid, var(--zg-accent));
  flex-shrink: 0;
}

.hsp-bar-track {
  width: 100%;
  height: 6px;
  border-radius: 999px;
  background-color: var(--zg-bg-muted);
  overflow: hidden;
}

.hsp-bar-track.is-thin {
  height: 4px;
}

.hsp-bar-fill {
  height: 100%;
  border-radius: 999px;
  background-color: var(--zg-item-solid, var(--zg-accent));
  transition: width 420ms var(--zg-ease);
}

.hsp-recent-row {
  display: block;
  padding: 8px 9px;
  border-radius: 10px;
  background-color: transparent;
  transition: background-color 130ms var(--zg-ease);
}

.hsp-recent-row:hover {
  background-color: var(--zg-bg-subtle);
}

.hsp-recent-row:hover .hsp-recent-title {
  color: var(--zg-item-text, var(--zg-accent-text));
}

.hsp-recent-dot {
  width: 6px;
  height: 6px;
  border-radius: 999px;
  background-color: var(--zg-item-solid, var(--zg-accent));
  flex-shrink: 0;
}

.hsp-recent-pct {
  color: var(--zg-item-text, var(--zg-accent-text));
}

.hsp-guest-card {
  display: flex;
  flex: 1;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 32px 24px;
  text-align: center;
  background: linear-gradient(180deg, var(--zg-accent-soft) 0%, transparent 56%);
}

.hsp-guest-brand {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 58px;
  height: 58px;
  border-radius: 16px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-card), var(--zg-specular-top);
}

.hsp-login-cta {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 100%;
  height: 39px;
  border-radius: 10px;
  background-color: var(--zg-accent);
  color: var(--zg-text-on-accent);
  font-size: 13.5px;
  font-weight: 600;
  box-shadow: 0 1px 2px rgba(13, 148, 136, 0.2), 0 8px 20px -10px rgba(13, 148, 136, 0.5),
    inset 0 1px 0 rgba(255, 255, 255, 0.22);
  transition:
    background-color 140ms var(--zg-ease),
    transform 140ms var(--zg-ease);
}

.hsp-login-cta:hover {
  background-color: var(--zg-accent-hover);
  transform: translateY(-1px);
}
</style>
