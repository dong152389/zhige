<script setup lang="ts">
/**
 * 门户笔记纯净阅读视图组件（`/notes` 与 `/notes/:slug`）。
 * 仅提供左目录导航、中间高质感 Markdown 阅读正文、右侧大纲滚动高亮、上下篇导航与阅读进度自动上报；
 * 所有文档编辑与目录管理能力均已隔离至独立管理后台（`/admin/notes`）。
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import {
  ArrowLeft,
  Calendar,
  ChevronRight,
  Clock,
  FileText,
  Folder,
  Layers,
  Lock,
} from 'lucide-vue-next'
import { ApiError } from '@/api/http'
import { getNoteBySlug, getNoteTree } from '@/api/notes'
import { upsertReadProgress } from '@/api/progress'
import { useReaderGuard } from '@/composables/useReaderGuard'
import MarkdownPreview from '@/components/editor/MarkdownPreview.vue'
import NotePrevNext from '@/components/notes/NotePrevNext.vue'
import NoteSidebarTree from '@/components/notes/NoteSidebarTree.vue'
import NoteToc from '@/components/notes/NoteToc.vue'
import NoteLayout from '@/layouts/NoteLayout.vue'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import { ErrorCode } from '@/types/api'
import type { TocItem } from '@/types/doc'
import type { NoteDetail, NoteTreeNode } from '@/types/note'
import { isAutomatedBrowser } from '@/utils/antiCrawl'
import {
  findFirstDocSlug,
  findTopSectionNode,
  type TopSectionItem,
} from '@/utils/docTree'
import { toastError } from '@/utils/feedback'
import {
  estimateReadMinutes,
  formatDate,
  formatWordCount,
} from '@/utils/format'
import { getHueStyle } from '@/utils/palette'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const siteStore = useSiteStore()

const treeNodes = ref<NoteTreeNode[]>([])
const treeLoading = ref(false)
const treeLoadedOnce = ref(false)
const sidebarCollapsed = ref(false)

const note = ref<NoteDetail | null>(null)
const noteLoading = ref(false)
const noteError = ref('')
const noteErrorStatus = ref<number | null>(null)

const tocItems = ref<TocItem[]>([])
const activeHeadingId = ref('')
const articleContainerRef = ref<HTMLElement | null>(null)
const automatedBlocked = ref(isAutomatedBrowser())

const watermarkText = computed(() => {
  const site = siteStore.site.title || '知阁'
  const viewer = authStore.user?.username || 'authorized'
  return `${site} · ${viewer}`
})

const articleTitleText = computed(() => note.value?.title || siteStore.site.title || '知阁笔记')

useReaderGuard({
  containerRef: articleContainerRef,
  watermarkText,
  articleTitle: articleTitleText,
})

let activeLoadSeq = 0
let initialProgressTimer: number | null = null
let scrollProgressTimer: number | null = null
let trackedDocId: string | null = null
let maxReportedPercent = -1
let lastReportedHeadingId = ''
let lastScrolledHashKey = ''

const currentSlug = computed(() => {
  const raw = route.params.slug
  return typeof raw === 'string' ? raw : ''
})

const preferredSectionSlug = computed(() =>
  typeof route.query.section === 'string' ? route.query.section.trim() : '',
)

const activeEmptySection = computed(() => {
  if (currentSlug.value || !preferredSectionSlug.value) return null
  return findTopSectionNode(treeNodes.value, preferredSectionSlug.value)
})

const displayedToc = computed<TocItem[]>(() => {
  if (tocItems.value.length > 0) return tocItems.value
  return note.value?.toc ?? []
})

const activeArticleEl = computed<HTMLElement | null>(() => articleContainerRef.value)

/** 清理阅读进度上报相关的延迟与节流定时器。 */
function clearProgressTimers(): void {
  if (initialProgressTimer !== null) {
    window.clearTimeout(initialProgressTimer)
    initialProgressTimer = null
  }
  if (scrollProgressTimer !== null) {
    window.clearTimeout(scrollProgressTimer)
    scrollProgressTimer = null
  }
}

/** 重置当前文章的阅读进度跟踪上下文。 */
function resetProgressTracking(): void {
  clearProgressTimers()
  trackedDocId = null
  maxReportedPercent = -1
  lastReportedHeadingId = ''
}

/**
 * 计算当前页面垂直滚动对应的阅读完成百分比（0~100）。
 *
 * @returns 四舍五入并限制在 0~100 范围内的阅读百分比
 */
function computeScrollProgress(): number {
  const docEl = document.documentElement
  const scrollable = docEl.scrollHeight - window.innerHeight
  if (scrollable <= 24) {
    return 100
  }
  const ratio = window.scrollY / scrollable
  return Math.max(0, Math.min(100, Math.round(ratio * 100)))
}

/**
 * 安全解码路由 hash 片段为标题元素 ID，防止畸形编码抛出异常。
 *
 * @param hash 原始路由 hash 字符串
 * @returns 解码并去除首尾空白后的标题 ID
 */
function safeDecodeHash(hash: string): string {
  const raw = hash.startsWith('#') ? hash.slice(1) : hash
  if (!raw) return ''
  try {
    return decodeURIComponent(raw).trim()
  } catch {
    return raw.trim()
  }
}

/**
 * 若当前路由携带 hash 锚点且尚未定位过，则平滑滚动至对应正文标题。
 *
 * @returns 异步定位完成后的 Promise
 */
async function scrollToRouteHashIfNeeded(): Promise<void> {
  const doc = note.value
  if (!doc) return
  const hashId = safeDecodeHash(route.hash)
  if (!hashId) return
  const hashKey = `${doc.id}#${hashId}`
  if (lastScrolledHashKey === hashKey) return

  await nextTick()
  const target = document.getElementById(hashId)
  if (!target) return

  lastScrolledHashKey = hashKey
  activeHeadingId.value = hashId
  target.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

/**
 * 向后端静默上报当前登录用户的阅读进度百分比与最近停留标题 ID。
 *
 * @param docId 目标文档 ID
 * @param percent 当前计算出的阅读百分比
 * @param headingId 当前视口激活的标题锚点 ID
 * @param force 是否忽略增量阈值强制上报
 * @returns 异步上报完成后的 Promise
 */
async function sendReadProgress(
  docId: string,
  percent: number,
  headingId: string,
  force = false,
): Promise<void> {
  if (!authStore.isAuthenticated || note.value?.id !== docId) return

  const clampedPercent = Math.max(0, Math.min(100, Math.round(percent)))
  const cleanHeading = headingId.trim()
  const nextPercent = Math.max(clampedPercent, maxReportedPercent >= 0 ? maxReportedPercent : 0)
  const percentIncreased =
    maxReportedPercent < 0 ||
    clampedPercent >= maxReportedPercent + 5 ||
    (clampedPercent === 100 && maxReportedPercent < 100)
  const headingChanged = Boolean(cleanHeading) && cleanHeading !== lastReportedHeadingId

  if (!force && !percentIncreased && !headingChanged) return

  maxReportedPercent = Math.max(maxReportedPercent, nextPercent)
  if (cleanHeading) {
    lastReportedHeadingId = cleanHeading
  }

  try {
    await upsertReadProgress(docId, {
      progressPercent: nextPercent,
      ...(cleanHeading ? { lastHeadingId: cleanHeading } : {}),
    })
  } catch {
    // 静默忽略阅读进度上报异常，绝不打断阅读体验
  }
}

/**
 * 在打开文章后延迟发起首次阅读进度上报，避免快速划过造成无效写入。
 *
 * @param docId 目标文档 ID
 */
function scheduleInitialProgressReport(docId: string): void {
  clearProgressTimers()
  if (!authStore.isAuthenticated) return

  trackedDocId = docId
  maxReportedPercent = -1
  lastReportedHeadingId = ''

  initialProgressTimer = window.setTimeout(() => {
    initialProgressTimer = null
    if (!authStore.isAuthenticated || note.value?.id !== docId) return
    const percent = computeScrollProgress()
    void sendReadProgress(docId, percent, activeHeadingId.value, true)
  }, 800)
}

/** 调度滚动防抖后的阅读进度上报（2000ms）。 */
function scheduleScrollProgressReport(): void {
  if (!authStore.isAuthenticated || !note.value) return
  const docId = note.value.id
  if (trackedDocId !== docId) return
  if (scrollProgressTimer !== null) {
    window.clearTimeout(scrollProgressTimer)
  }
  scrollProgressTimer = window.setTimeout(() => {
    scrollProgressTimer = null
    if (!authStore.isAuthenticated || note.value?.id !== docId) return
    const percent = computeScrollProgress()
    void sendReadProgress(docId, percent, activeHeadingId.value, false)
  }, 2000)
}

/** 监听阅读视图页面滚动事件以触发阅读进度防抖上报。 */
function handleReaderScroll(): void {
  if (!authStore.isAuthenticated || !note.value) return
  scheduleScrollProgressReport()
}

/**
 * 接收右侧大纲组件同步的当前激活标题 ID，并按需触发阅读进度更新。
 *
 * @param id 当前激活的标题锚点 ID
 */
function handleActiveHeadingChange(id: string): void {
  activeHeadingId.value = id
  if (id && trackedDocId && authStore.isAuthenticated) {
    scheduleScrollProgressReport()
  }
}

/** 根据当前文章标题与站点名称同步浏览器标签页标题。 */
function updateDocumentTitle(): void {
  const siteTitle = siteStore.site.title || '知阁'
  if (note.value?.title) {
    document.title = `${note.value.title} · ${siteTitle}`
  } else {
    document.title = `笔记 · ${siteTitle}`
  }
}

/**
 * 过滤目录树仅保留已发布的文章与非空分组，确保门户阅读侧不混入未发布草稿节点。
 *
 * @param nodes 后端返回的原始目录树节点数组
 * @returns 适合门户阅读端展示的纯净目录树
 */
function filterPortalTree(nodes: NoteTreeNode[]): NoteTreeNode[] {
  const result: NoteTreeNode[] = []
  for (const node of nodes) {
    const children = filterPortalTree(node.children ?? [])
    if (node.nodeType === 'LINK') {
      result.push({ ...node, children: [] })
      continue
    }
    if (node.nodeType === 'DOC') {
      if (node.isPublished) {
        result.push({ ...node, readable: true, children })
      } else if (children.length > 0) {
        result.push({ ...node, readable: false, children })
      }
      continue
    }
    if (node.nodeType === 'GROUP' && children.length > 0) {
      result.push({ ...node, readable: false, children })
    }
  }
  return result
}

/**
 * 拉取左侧只读目录树数据并同步顶栏专题列表。
 *
 * @returns 门户可见目录树节点数组
 */
async function fetchTree(): Promise<NoteTreeNode[]> {
  treeLoading.value = true
  try {
    const rawList = await getNoteTree()
    const portalList = filterPortalTree(rawList)
    treeNodes.value = portalList
    treeLoadedOnce.value = true
    siteStore.setTopSectionsFromTree(portalList)
    return portalList
  } catch (error: unknown) {
    if (!treeLoadedOnce.value) {
      toastError(error instanceof ApiError ? error.message : '加载目录树失败')
    }
    treeLoadedOnce.value = true
    return treeNodes.value
  } finally {
    treeLoading.value = false
  }
}

/**
 * 按 Slug 加载文章阅读详情并初始化锚点定位与阅读进度上报。
 *
 * @param slug 目标文章唯一 Slug
 * @returns 异步加载完成后的 Promise
 */
async function loadNote(slug: string): Promise<void> {
  if (!slug) {
    note.value = null
    noteError.value = ''
    noteErrorStatus.value = null
    return
  }

  // 兼容旧链接 `?edit=1`：自动导向管理后台编辑页
  if (route.query.edit === '1') {
    await router.replace(`/admin/notes/${encodeURIComponent(slug)}`)
    return
  }

  const seq = ++activeLoadSeq
  noteLoading.value = true
  noteError.value = ''
  noteErrorStatus.value = null

  try {
    const detail = await getNoteBySlug(slug)
    if (seq !== activeLoadSeq) return
    note.value = detail
    tocItems.value = detail.toc ?? []
    activeHeadingId.value = ''
    updateDocumentTitle()
    void scrollToRouteHashIfNeeded()
    scheduleInitialProgressReport(detail.id)
  } catch (error: unknown) {
    if (seq !== activeLoadSeq) return
    note.value = null
    if (error instanceof ApiError) {
      if (error.status === 401 || error.code === ErrorCode.UNAUTHORIZED) {
        authStore.clearSession()
        void router.replace({
          name: 'login',
          query: { redirect: route.fullPath },
        })
        return
      }
      noteErrorStatus.value = error.status ?? null
      noteError.value = error.message || '笔记不存在或无权访问'
    } else {
      noteErrorStatus.value = null
      noteError.value = '加载文章失败，请稍后重试'
    }
  } finally {
    if (seq === activeLoadSeq) {
      noteLoading.value = false
    }
  }
}

/**
 * 处理 `/notes` 索引路由，自动重定向至指定专题或全站第一篇可读文档。
 *
 * @returns 异步解析与跳转完成后的 Promise
 */
async function handleIndexRoute(): Promise<void> {
  const list = await fetchTree()
  if (preferredSectionSlug.value) {
    const section = findTopSectionNode(list, preferredSectionSlug.value)
    if (section) {
      const firstInSection = findFirstDocSlug([section])
      if (firstInSection) {
        await router.replace(`/notes/${encodeURIComponent(firstInSection)}`)
        return
      }
      note.value = null
      noteError.value = ''
      updateDocumentTitle()
      return
    }
  }
  const firstSlug = findFirstDocSlug(list)
  if (firstSlug) {
    await router.replace(`/notes/${encodeURIComponent(firstSlug)}`)
  } else {
    note.value = null
    noteError.value = ''
    updateDocumentTitle()
  }
}

/**
 * 处理左侧目录树文档节点点击并导航至对应阅读页。
 *
 * @param node 被点击的目录节点
 * @returns 路由导航完成后的 Promise
 */
async function handleSelectNode(node: NoteTreeNode): Promise<void> {
  if (node.nodeType !== 'DOC' || !node.slug || !node.readable) return
  if (node.slug === currentSlug.value) return
  await router.push(`/notes/${encodeURIComponent(node.slug)}`)
}

/**
 * 处理目录树顶层专题切换事件，跳转到该专题首篇文档或空专题占位视图。
 *
 * @param section 被选中的一级专题
 * @returns 路由导航完成后的 Promise
 */
async function handleSelectSection(section: TopSectionItem): Promise<void> {
  if (section.firstDocSlug) {
    if (section.firstDocSlug === currentSlug.value) return
    await router.push(`/notes/${encodeURIComponent(section.firstDocSlug)}`)
    return
  }
  await router.push({ path: '/notes', query: { section: section.slug } })
}

/**
 * 将当前激活的一级专题 ID 同步至站点 Store，供顶栏导航高亮。
 *
 * @param sectionId 当前激活的专题 ID，无则为 null
 */
function handleActiveSectionChange(sectionId: string | null): void {
  siteStore.setActiveSectionId(sectionId)
}

onBeforeRouteUpdate((to, from) => {
  if (to.params.slug !== from.params.slug) {
    resetProgressTracking()
    lastScrolledHashKey = ''
  }
  return true
})

watch(
  [() => route.params.slug, () => route.query.section],
  async ([slug]) => {
    const slugStr = typeof slug === 'string' ? slug : ''
    if (!slugStr) {
      await handleIndexRoute()
      return
    }
    if (!treeLoadedOnce.value) {
      await fetchTree()
    }
    await loadNote(slugStr)
  },
)

watch(
  () => tocItems.value,
  () => {
    void scrollToRouteHashIfNeeded()
  },
  { flush: 'post' },
)

watch(
  () => route.hash,
  (nextHash, prevHash) => {
    if (nextHash !== prevHash) {
      lastScrolledHashKey = ''
      void scrollToRouteHashIfNeeded()
    }
  },
)

watch(
  () => siteStore.site.title,
  () => updateDocumentTitle(),
)

onMounted(async () => {
  window.addEventListener('scroll', handleReaderScroll, { passive: true })
  await siteStore.fetchSiteInfo()
  if (currentSlug.value) {
    await Promise.all([fetchTree(), loadNote(currentSlug.value)])
  } else {
    await handleIndexRoute()
  }
})

onBeforeUnmount(() => {
  resetProgressTracking()
  siteStore.setActiveSectionId(null)
  window.removeEventListener('scroll', handleReaderScroll)
})
</script>

<template>
  <NoteLayout
    :hide-toc="!note || displayedToc.length === 0"
    :sidebar-collapsed="sidebarCollapsed"
    @toggle-sidebar="sidebarCollapsed = !sidebarCollapsed"
  >
    <!-- 左栏：纯净只读目录树 -->
    <template #sidebar>
      <NoteSidebarTree
        :nodes="treeNodes"
        :active-slug="currentSlug"
        :preferred-section-slug="preferredSectionSlug"
        :owner-mode="false"
        :loading="treeLoading"
        @select-node="handleSelectNode"
        @select-section="handleSelectSection"
        @active-section-change="handleActiveSectionChange"
      />
    </template>

    <!-- 右栏：大纲 TOC -->
    <template #toc>
      <NoteToc
        :items="displayedToc"
        :container-el="activeArticleEl"
        @active-change="handleActiveHeadingChange"
      />
    </template>

    <!-- 中栏：纯净正文阅读区 -->
    <div class="nv-reader-col">
      <!-- 自动化/无头爬虫拦截态 -->
      <div
        v-if="automatedBlocked"
        class="flex flex-col items-center justify-center rounded-card border border-line bg-subtle/60 px-6 py-20 text-center"
      >
        <span class="inline-flex h-12 w-12 items-center justify-center rounded-card bg-muted text-ink-faint">
          <Lock :size="20" />
        </span>
        <h1 class="mt-4 text-[18px] font-semibold text-ink-primary">
          检测到自动化访问环境
        </h1>
        <p class="mt-1.5 max-w-[380px] text-[13.5px] text-ink-muted">
          为防止自动化采集与爬取，当前页面禁止在无头浏览器或自动化脚本环境下渲染正文，请使用常规浏览器访问。
        </p>
      </div>

      <!-- 加载骨架 -->
      <div v-else-if="noteLoading && !note" class="space-y-6 py-4">
        <div class="h-4 w-40 rounded bg-muted animate-pulse" />
        <div class="h-9 w-3/4 rounded bg-muted animate-pulse" />
        <div class="h-4 w-56 rounded bg-muted animate-pulse" />
        <div class="space-y-3 pt-4">
          <div
            v-for="n in 8"
            :key="n"
            class="h-4 rounded bg-muted animate-pulse"
            :style="{ width: `${70 + ((n * 11) % 28)}%` }"
          />
        </div>
      </div>

      <!-- 错误或 404 态 -->
      <div
        v-else-if="noteError"
        class="flex flex-col items-center justify-center rounded-card border border-line bg-subtle/60 px-6 py-20 text-center"
      >
        <span class="inline-flex h-12 w-12 items-center justify-center rounded-card bg-muted text-ink-faint">
          <Lock v-if="noteErrorStatus === 403" :size="20" />
          <FileText v-else :size="20" />
        </span>
        <h1 class="mt-4 text-[18px] font-semibold text-ink-primary">
          {{ noteErrorStatus === 403 ? '该文章为私密内容' : '未找到该笔记' }}
        </h1>
        <p class="mt-1.5 max-w-[380px] text-[13.5px] text-ink-muted">
          {{ noteError }}
        </p>
        <div class="mt-6 flex items-center gap-3">
          <RouterLink
            to="/"
            class="inline-flex h-9 items-center gap-1.5 rounded-control border border-line bg-elevated px-4 text-[13px] font-medium text-ink-secondary hover:border-line-strong hover:text-ink-primary"
          >
            <ArrowLeft :size="14" />
            返回首页
          </RouterLink>
        </div>
      </div>

      <!-- 空状态 -->
      <div
        v-else-if="!currentSlug && !noteLoading"
        class="flex flex-col items-center justify-center rounded-card border border-dashed border-line-strong bg-subtle/50 px-6 py-24 text-center"
      >
        <span class="inline-flex h-12 w-12 items-center justify-center rounded-card bg-muted text-ink-faint">
          <Folder v-if="activeEmptySection" :size="22" />
          <FileText v-else :size="22" />
        </span>
        <h1 class="mt-4 text-[18px] font-semibold text-ink-primary">
          {{ activeEmptySection ? `「${activeEmptySection.title}」暂无已发布文档` : '暂无可阅读的笔记' }}
        </h1>
        <p class="mt-1.5 max-w-[380px] text-[13.5px] text-ink-muted">
          {{
            activeEmptySection
              ? '该专题内容正在整理中，请稍后再来访问。'
              : '站点内容正在整理中，请稍后再来访问。'
          }}
        </p>
        <RouterLink
          to="/"
          class="mt-6 inline-flex h-9 items-center gap-1.5 rounded-control border border-line bg-elevated px-4 text-[13px] font-medium text-ink-secondary hover:border-line-strong hover:text-ink-primary"
        >
          <ArrowLeft :size="14" />
          返回首页
        </RouterLink>
      </div>

      <!-- 正文阅读视图 -->
      <article v-else-if="note" class="nv-article">
        <!-- 面包屑导航 -->
        <div v-if="note.breadcrumbs.length > 0" class="mb-5">
          <nav
            class="flex flex-wrap items-center gap-1 text-[12.5px] text-ink-muted"
            aria-label="面包屑"
          >
            <RouterLink to="/notes" class="transition-colors hover:text-ink-primary">笔记</RouterLink>
            <template v-for="(crumb, idx) in note.breadcrumbs" :key="`${crumb.slug}-${idx}`">
              <ChevronRight :size="12.5" class="text-ink-faint" />
              <RouterLink
                v-if="crumb.readable && crumb.slug && crumb.slug !== note.slug"
                :to="`/notes/${encodeURIComponent(crumb.slug)}`"
                class="transition-colors hover:text-ink-primary"
              >
                {{ crumb.title }}
              </RouterLink>
              <span
                v-else
                :class="crumb.slug === note.slug ? 'text-ink-primary font-medium' : 'text-ink-muted'"
              >
                {{ crumb.title }}
              </span>
            </template>
          </nav>
        </div>

        <!-- 标题与元信息 -->
        <header class="mb-8 border-b border-line-subtle pb-6">
          <h1 class="text-[clamp(1.65rem,2.8vw,2.15rem)] font-bold leading-[1.22] tracking-[-0.03em] text-ink-primary [text-wrap:balance]">
            {{ note.title }}
          </h1>

          <div class="zg-tabular mt-4 flex flex-wrap items-center gap-x-4 gap-y-2 text-[12.5px] text-ink-muted">
            <span class="inline-flex items-center gap-1.5">
              <Calendar :size="13" class="text-ink-faint" />
              {{ formatDate(note.lastPublishedAt || note.updatedAt) }}
            </span>
            <span class="inline-flex items-center gap-1.5">
              <Clock :size="13" class="text-ink-faint" />
              约 {{ estimateReadMinutes(note.wordCount) }} 分钟 · {{ formatWordCount(note.wordCount) }}
            </span>
            <span v-if="note.currentVersionNo > 0" class="font-mono text-[11.5px] text-ink-faint">
              v{{ note.currentVersionNo }}
            </span>
            <span
              v-if="note.visibility === 'PRIVATE'"
              class="inline-flex items-center gap-1 rounded-full border border-[var(--zg-callout-warning-border)] bg-[var(--zg-callout-warning-bg)] px-2 py-0.5 text-[11px] font-medium text-[var(--zg-callout-warning-title)]"
            >
              <Lock :size="10.5" />
              私密
            </span>
          </div>

          <!-- 分类与标签 -->
          <div
            v-if="note.category || (note.tags && note.tags.length > 0)"
            class="mt-3.5 flex flex-wrap items-center gap-2"
          >
            <RouterLink
              v-if="note.category"
              :to="{ path: '/', query: { category: note.category } }"
              class="nv-cat-pill"
              :style="getHueStyle(note.category)"
            >
              <Layers :size="11.5" />
              <span>{{ note.category }}</span>
            </RouterLink>

            <RouterLink
              v-for="tag in note.tags"
              :key="`note-tag-${tag}`"
              :to="{ path: '/', query: { tag } }"
              class="nv-tag-pill"
              :style="getHueStyle(tag)"
            >
              <span class="nv-tag-hash">#</span>{{ tag }}
            </RouterLink>
          </div>
        </header>

        <!-- 单渲染管线正文 -->
        <div ref="articleContainerRef">
          <MarkdownPreview
            :markdown="note.content"
            embedded
            empty-hint="这篇笔记暂时还没有正文内容。"
            @toc-change="tocItems = $event"
          />
        </div>

        <!-- 底部上下篇导航 -->
        <div class="mt-14">
          <NotePrevNext
            :prev-doc="note.prevDoc"
            :next-doc="note.nextDoc"
            :accent-key="note.category || note.title"
          />
        </div>
      </article>
    </div>
  </NoteLayout>
</template>

<style scoped>
.nv-reader-col {
  width: 100%;
  max-width: var(--zg-prose-max-width);
  margin: 0 auto;
}

.nv-cat-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 25px;
  padding: 0 9px;
  border-radius: 7px;
  border: 1px solid var(--zg-item-border, var(--zg-accent-border));
  background-color: var(--zg-item-bg, var(--zg-accent-soft));
  color: var(--zg-item-text, var(--zg-accent-text));
  font-size: 11.5px;
  font-weight: 560;
  transition: background-color 140ms var(--zg-ease), border-color 140ms var(--zg-ease);
}

.nv-cat-pill:hover {
  border-color: var(--zg-item-solid, var(--zg-accent));
  background-color: var(--zg-item-bg-hover, var(--zg-accent-soft-hover));
}

.nv-tag-pill {
  display: inline-flex;
  align-items: center;
  height: 24px;
  padding: 0 9px;
  border-radius: 999px;
  border: 1px solid var(--zg-item-border, var(--zg-border-default));
  background-color: var(--zg-item-bg, var(--zg-bg-subtle));
  color: var(--zg-item-text, var(--zg-text-secondary));
  font-size: 11.5px;
  font-weight: 520;
  transition: background-color 140ms var(--zg-ease), border-color 140ms var(--zg-ease);
}

.nv-tag-pill:hover {
  border-color: var(--zg-item-solid, var(--zg-accent));
  background-color: var(--zg-item-bg-hover, var(--zg-accent-soft));
}

.nv-tag-hash {
  margin-right: 1px;
  opacity: 0.65;
}
</style>
