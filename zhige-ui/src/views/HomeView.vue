<script setup lang="ts">
/**
 * 站点首页视图组件。
 * 展示紧凑编辑刊头、专题导览 Bento 与阅读进度面板、支持分类/标签/分页筛选的最新文章流，以及右侧标签云与分类卡片。
 */
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter, type LocationQueryRaw } from 'vue-router'
import { NPagination } from 'naive-ui'
import {
  ArrowRight,
  FilePlus2,
  FileText,
  Layers,
  Lock,
  Tag,
  X,
} from 'lucide-vue-next'
import { ApiError } from '@/api/http'
import { createNoteNode } from '@/api/notes'
import { getHomeArticles, getHomeData } from '@/api/site'
import CategoryListCard from '@/components/home/CategoryListCard.vue'
import HomeShowcasePanel from '@/components/home/HomeShowcasePanel.vue'
import TagCloudCard from '@/components/home/TagCloudCard.vue'
import SiteLayout from '@/layouts/SiteLayout.vue'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import type { HomeData, RecentDoc } from '@/types/site'
import { toastError, toastSuccess } from '@/utils/feedback'
import { formatDate, formatWordCount } from '@/utils/format'
import { getHueStyle } from '@/utils/palette'
import { isTaxonomyEqual } from '@/utils/taxonomy'

const PAGE_SIZE = 10

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const siteStore = useSiteStore()

const loading = ref(true)
const errorMessage = ref('')
const home = ref<HomeData | null>(null)
const creatingNote = ref(false)

const articles = ref<RecentDoc[]>([])
const articleTotal = ref(0)
const articlesLoading = ref(false)
const articlesError = ref('')

const articlesSectionRef = ref<HTMLElement | null>(null)
let homeReqSeq = 0
let articlesReqSeq = 0

const activeCategory = computed(() =>
  typeof route.query.category === 'string' ? route.query.category.trim() : '',
)
const activeTag = computed(() =>
  typeof route.query.tag === 'string' ? route.query.tag.trim() : '',
)
const currentPage = computed(() => {
  const raw = route.query.page
  if (typeof raw !== 'string') return 1
  const parsed = Number.parseInt(raw, 10)
  return Number.isFinite(parsed) && parsed > 0 ? parsed : 1
})
const hasActiveFilter = computed(() => Boolean(activeCategory.value || activeTag.value))

const site = computed(() => home.value?.site ?? siteStore.site)

const sectionHeading = computed(() => {
  if (activeCategory.value && activeTag.value) {
    return `${activeCategory.value} · #${activeTag.value}`
  }
  if (activeCategory.value) {
    return activeCategory.value
  }
  if (activeTag.value) {
    return `#${activeTag.value}`
  }
  return '最新文章'
})

const sectionSubtitle = computed(() =>
  hasActiveFilter.value
    ? `筛选出 ${articleTotal.value} 篇匹配文章`
    : '近期更新与发布的笔记沉淀',
)

/**
 * 根据分类、标签和页码构建同步至 URL 的查询参数对象。
 *
 * @param next 目标筛选与分页状态
 * @returns 清理空值与默认页码后的路由查询参数
 */
function buildQuery(next: { category?: string; tag?: string; page?: number }): LocationQueryRaw {
  const query: LocationQueryRaw = {}
  const cat = next.category?.trim() ?? ''
  const tag = next.tag?.trim() ?? ''
  const page = next.page ?? 1
  if (cat) query.category = cat
  if (tag) query.tag = tag
  if (page > 1) query.page = String(page)
  return query
}

/**
 * 导航至指定的筛选与分页查询状态。
 *
 * @param next 目标筛选与分页参数
 * @returns 路由跳转完成后的 Promise
 */
async function navigateFilter(next: {
  category?: string
  tag?: string
  page?: number
}): Promise<void> {
  await router.push({
    path: '/',
    query: buildQuery(next),
  })
}

/**
 * 切换首页文章流的分类筛选条件，并重置至第 1 页。
 *
 * @param category 目标分类名称（为空或与当前相同时取消筛选）
 */
function handleSelectCategory(category: string): void {
  const trimmed = category.trim()
  const nextCategory =
    !trimmed || isTaxonomyEqual(trimmed, activeCategory.value) ? '' : trimmed
  void navigateFilter({
    category: nextCategory,
    tag: activeTag.value,
    page: 1,
  })
}

/**
 * 切换首页文章流的标签筛选条件，并重置至第 1 页。
 *
 * @param tag 目标标签名称（为空或与当前相同时取消筛选）
 */
function handleSelectTag(tag: string): void {
  const trimmed = tag.trim()
  const nextTag = !trimmed || isTaxonomyEqual(trimmed, activeTag.value) ? '' : trimmed
  void navigateFilter({
    category: activeCategory.value,
    tag: nextTag,
    page: 1,
  })
}

/** 仅清除当前分类筛选条件并保留标签筛选。 */
function handleClearCategory(): void {
  void navigateFilter({
    category: '',
    tag: activeTag.value,
    page: 1,
  })
}

/** 仅清除当前标签筛选条件并保留分类筛选。 */
function handleClearTag(): void {
  void navigateFilter({
    category: activeCategory.value,
    tag: '',
    page: 1,
  })
}

/** 清除全部筛选条件并回到第 1 页。 */
function handleClearAllFilters(): void {
  void navigateFilter({ page: 1 })
}

/**
 * 切换文章列表页码并平滑滚动回文章流顶部。
 *
 * @param page 目标页码（从 1 开始）
 * @returns 路由切换完成后的 Promise
 */
async function handlePageChange(page: number): Promise<void> {
  await navigateFilter({
    category: activeCategory.value,
    tag: activeTag.value,
    page,
  })
  articlesSectionRef.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

/**
 * 依据当前分类、标签与页码分页加载首页文章列表，使用请求序号防止竞态覆盖。
 *
 * @returns 异步加载完成后的 Promise
 */
async function loadArticles(): Promise<void> {
  const seq = ++articlesReqSeq
  articlesLoading.value = true
  articlesError.value = ''
  try {
    const result = await getHomeArticles({
      category: activeCategory.value || undefined,
      tag: activeTag.value || undefined,
      page: currentPage.value,
      size: PAGE_SIZE,
    })
    if (seq !== articlesReqSeq) return
    articles.value = result.records ?? []
    articleTotal.value = result.total ?? 0
  } catch (error: unknown) {
    if (seq !== articlesReqSeq) return
    articlesError.value =
      error instanceof ApiError ? error.message : '加载文章列表失败，请稍后重试'
  } finally {
    if (seq === articlesReqSeq) {
      articlesLoading.value = false
    }
  }
}

/**
 * 并行或按需加载首页快照数据与文章列表，无筛选首屏尽量复用快照结果减少请求。
 *
 * @returns 异步加载完成后的 Promise
 */
async function loadHomeAndArticles(): Promise<void> {
  const seq = ++homeReqSeq
  loading.value = true
  errorMessage.value = ''

  const needSeparateArticles = hasActiveFilter.value || currentPage.value > 1
  if (needSeparateArticles) {
    const homeTask = getHomeData()
    const articlesTask = loadArticles()
    try {
      const data = await homeTask
      if (seq !== homeReqSeq) return
      home.value = data
      siteStore.applySiteInfo(data.site)
    } catch (error: unknown) {
      if (seq !== homeReqSeq) return
      errorMessage.value =
        error instanceof ApiError ? error.message : '加载首页内容失败，请稍后重试'
    } finally {
      if (seq === homeReqSeq) {
        loading.value = false
      }
    }
    await articlesTask
    return
  }

  try {
    const data = await getHomeData()
    if (seq !== homeReqSeq) return
    home.value = data
    siteStore.applySiteInfo(data.site)

    // 未筛选第 1 页：若首页快照已包含全部文章且不超过分页大小则直接复用，否则请求标准分页
    if (
      data.totalPublishedDocs <= PAGE_SIZE &&
      data.recentDocs.length === data.totalPublishedDocs
    ) {
      articles.value = data.recentDocs
      articleTotal.value = data.totalPublishedDocs
      articlesError.value = ''
      articlesLoading.value = false
    } else {
      await loadArticles()
    }
  } catch (error: unknown) {
    if (seq !== homeReqSeq) return
    errorMessage.value =
      error instanceof ApiError ? error.message : '加载首页内容失败，请稍后重试'
  } finally {
    if (seq === homeReqSeq) {
      loading.value = false
    }
  }
}

/**
 * 快速创建一篇新的公开笔记并直接跳转至原地编辑视图。
 *
 * @returns 异步创建与跳转完成后的 Promise
 */
async function handleCreateFirstNote(): Promise<void> {
  if (creatingNote.value) return
  creatingNote.value = true
  try {
    const created = await createNoteNode({
      nodeType: 'DOC',
      title: '未命名笔记',
      visibility: 'PUBLIC',
    })
    toastSuccess('已创建新笔记')
    await router.push({
      path: `/notes/${encodeURIComponent(created.slug)}`,
      query: { edit: '1', _r: String(Date.now()) },
    })
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '新建笔记失败')
  } finally {
    creatingNote.value = false
  }
}

watch(
  [activeCategory, activeTag, currentPage],
  () => {
    if (!home.value) return
    void loadArticles()
  },
)

watch(
  () => authStore.isAuthenticated,
  () => {
    void loadHomeAndArticles()
  },
)

onMounted(() => {
  void loadHomeAndArticles()
})
</script>

<template>
  <SiteLayout>
    <!-- 主内容区域：紧凑刊头 + 一体化专题导览 Bento + 双栏博客流 -->
    <div class="mx-auto max-w-[1200px] px-4 pb-12 pt-6 sm:px-6 sm:pt-7">
      <!-- 错误态 -->
      <div
        v-if="errorMessage && !loading"
        class="rounded-[18px] border border-[var(--zg-callout-danger-border)] bg-[var(--zg-callout-danger-bg)] px-6 py-10 text-center"
      >
        <p class="text-[14px] text-[var(--zg-callout-danger-title)]">{{ errorMessage }}</p>
        <button
          type="button"
          class="mt-4 inline-flex h-9 items-center rounded-control border border-line bg-elevated px-4 text-[13px] font-medium text-ink-primary cursor-pointer shadow-soft hover:border-line-strong"
          @click="loadHomeAndArticles"
        >
          重新加载
        </button>
      </div>

      <!-- 首次加载骨架 -->
      <div v-else-if="loading && !home" class="space-y-6">
        <div class="flex flex-wrap items-center justify-between gap-3">
          <div class="h-7 w-56 rounded-lg bg-elevated/80 animate-pulse" />
          <div class="h-7 w-40 rounded-full bg-elevated/80 animate-pulse" />
        </div>
        <div class="grid grid-cols-1 gap-5 lg:grid-cols-[minmax(0,1fr)_280px]">
          <div class="h-[364px] rounded-[18px] border border-line bg-elevated/80 shadow-card animate-pulse" />
          <div class="h-[364px] rounded-[18px] border border-line bg-elevated/80 shadow-card animate-pulse" />
        </div>
        <div class="grid grid-cols-1 items-start gap-8 pt-2 lg:grid-cols-[minmax(0,1fr)_312px]">
          <div class="h-[420px] rounded-[18px] border border-line bg-elevated/80 shadow-card animate-pulse" />
          <div class="space-y-5">
            <div class="h-[196px] rounded-[16px] border border-line bg-elevated/80 shadow-card animate-pulse" />
            <div class="h-[212px] rounded-[16px] border border-line bg-elevated/80 shadow-card animate-pulse" />
          </div>
        </div>
      </div>

      <template v-else-if="home">
        <!-- 紧凑编辑刊头 -->
        <header class="mb-5 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
          <div class="flex min-w-0 flex-wrap items-baseline gap-x-3.5 gap-y-1 sm:flex-nowrap sm:items-center">
            <h1 class="shrink-0 text-[clamp(1.375rem,2.1vw,1.5rem)] font-bold leading-[1.2] tracking-[-0.03em] text-ink-primary">
              {{ site.title }}
            </h1>
            <span
              v-if="site.tagline"
              class="hidden h-4 w-px shrink-0 bg-[var(--zg-border-strong)] sm:inline-block"
              aria-hidden="true"
            />
            <p
              v-if="site.tagline"
              class="min-w-0 truncate text-[13.5px] leading-[1.5] text-ink-secondary"
            >
              {{ site.tagline }}
            </p>
          </div>

          <div class="flex shrink-0 flex-wrap items-center gap-2">
            <span class="home-masthead-stat zg-tabular">
              <span>{{ home.totalPublishedDocs }} 篇技术笔记</span>
              <template v-if="(home.showcaseSections?.length ?? 0) > 0">
                <span class="opacity-35">·</span>
                <span>{{ home.showcaseSections.length }} 大专题</span>
              </template>
            </span>

            <button
              v-if="authStore.isAuthenticated"
              type="button"
              :disabled="creatingNote"
              class="home-masthead-cta"
              @click="handleCreateFirstNote"
            >
              <FilePlus2 :size="13.5" />
              <span>新建笔记</span>
            </button>
          </div>
        </header>

        <!-- 顶部：一体化专题导览 Bento + 签名阅读进度面板 -->
        <HomeShowcasePanel
          :sections="home.showcaseSections ?? []"
          :site="site"
          :total-published-docs="home.totalPublishedDocs"
          :first-doc-slug="home.firstDocSlug"
          :loading="loading"
          :creating-note="creatingNote"
          class="mb-9 sm:mb-10"
          @create-note="handleCreateFirstNote"
        />

        <div class="grid grid-cols-1 items-start gap-8 lg:grid-cols-[minmax(0,1fr)_312px]">
          <!-- 左主列：统一纸面文章流 -->
          <section ref="articlesSectionRef" class="min-w-0 scroll-mt-[80px]">
            <div class="mb-4 flex flex-wrap items-end justify-between gap-3 px-0.5">
              <div class="min-w-0">
                <h2 class="truncate text-[19px] font-bold tracking-[-0.025em] text-ink-primary">
                  {{ sectionHeading }}
                </h2>
                <p class="mt-0.5 text-[13px] text-ink-muted">{{ sectionSubtitle }}</p>
              </div>
              <span
                v-if="!hasActiveFilter && home.totalPublishedDocs > 0"
                class="zg-tabular font-mono text-[12px] text-ink-faint"
              >
                {{ home.totalPublishedDocs }} 篇已发布
              </span>
            </div>

            <!-- 当前激活筛选条 -->
            <div
              v-if="hasActiveFilter"
              class="mb-4 flex flex-wrap items-center justify-between gap-2.5 rounded-[14px] border border-line bg-subtle/80 px-4 py-2.5"
            >
              <div class="flex flex-wrap items-center gap-2">
                <span class="text-[12px] font-medium text-ink-secondary">当前筛选：</span>

                <button
                  v-if="activeCategory"
                  type="button"
                  class="home-filter-chip"
                  :style="getHueStyle(activeCategory)"
                  title="移除分类筛选"
                  @click="handleClearCategory"
                >
                  <Layers :size="11.5" />
                  <span>分类：{{ activeCategory }}</span>
                  <X :size="11.5" class="opacity-70" />
                </button>

                <button
                  v-if="activeTag"
                  type="button"
                  class="home-filter-chip"
                  :style="getHueStyle(activeTag)"
                  title="移除标签筛选"
                  @click="handleClearTag"
                >
                  <Tag :size="11.5" />
                  <span>标签：#{{ activeTag }}</span>
                  <X :size="11.5" class="opacity-70" />
                </button>
              </div>

              <div class="flex shrink-0 items-center gap-3">
                <span class="zg-tabular font-mono text-[11.5px] text-ink-muted">
                  共 {{ articleTotal }} 篇
                </span>
                <button
                  type="button"
                  class="border-0 bg-transparent p-0 text-[12px] font-medium text-accent-text cursor-pointer transition-colors hover:text-accent-hover"
                  @click="handleClearAllFilters"
                >
                  清除筛选
                </button>
              </div>
            </div>

            <!-- 文章列表错误态 -->
            <div
              v-if="articlesError && !articlesLoading"
              class="rounded-[18px] border border-[var(--zg-callout-danger-border)] bg-[var(--zg-callout-danger-bg)] px-6 py-8 text-center"
            >
              <p class="text-[13.5px] text-[var(--zg-callout-danger-title)]">{{ articlesError }}</p>
              <button
                type="button"
                class="mt-3.5 inline-flex h-8 items-center rounded-control border border-line bg-elevated px-3.5 text-[12.5px] font-medium text-ink-primary cursor-pointer shadow-soft hover:border-line-strong"
                @click="loadArticles"
              >
                重试
              </button>
            </div>

            <!-- 筛选/翻页加载骨架 -->
            <div
              v-else-if="articlesLoading && articles.length === 0"
              class="home-paper-sheet divide-y divide-[var(--zg-border-subtle)]"
            >
              <div v-for="n in 4" :key="n" class="space-y-2.5 px-6 py-6">
                <div class="h-4 w-44 rounded bg-muted animate-pulse" />
                <div class="h-5 w-3/4 rounded bg-muted animate-pulse" />
                <div class="h-4 w-full rounded bg-muted animate-pulse" />
              </div>
            </div>

            <!-- 统一纸面容器文章流 -->
            <template v-else-if="articles.length > 0">
              <div
                class="home-paper-sheet divide-y divide-[var(--zg-border-subtle)] transition-opacity duration-150"
                :class="{ 'opacity-60 pointer-events-none': articlesLoading }"
              >
                <article
                  v-for="doc in articles"
                  :key="doc.id"
                  class="home-article-row group"
                >
                  <!-- 顶部元信息栏：分类 pill + 目录路径 + 私密标记 + 日期/字数 -->
                  <div class="flex flex-wrap items-center justify-between gap-x-3 gap-y-1.5 text-[12px] text-ink-faint">
                    <div class="flex flex-wrap items-center gap-1.5">
                      <button
                        v-if="doc.category"
                        type="button"
                        class="home-cat-pill"
                        :style="getHueStyle(doc.category)"
                        :class="{ 'is-active': isTaxonomyEqual(doc.category, activeCategory) }"
                        @click="handleSelectCategory(doc.category)"
                      >
                        <Layers :size="11" />
                        <span>{{ doc.category }}</span>
                      </button>

                      <span v-if="doc.parentPath.length > 0" class="inline-flex items-center gap-1">
                        <template v-for="(seg, idx) in doc.parentPath" :key="`${doc.id}-p-${idx}`">
                          <span class="rounded-md bg-muted/85 px-1.5 py-0.5 text-[11px] font-medium text-ink-muted">
                            {{ seg }}
                          </span>
                          <span v-if="idx < doc.parentPath.length - 1" class="opacity-45">/</span>
                        </template>
                      </span>

                      <span
                        v-if="authStore.isAuthenticated && doc.visibility === 'PRIVATE'"
                        class="inline-flex items-center gap-1 rounded-full border border-[var(--zg-callout-warning-border)] bg-[var(--zg-callout-warning-bg)] px-2 py-0.5 text-[10.5px] font-medium text-[var(--zg-callout-warning-title)]"
                      >
                        <Lock :size="10" />
                        私密
                      </span>
                    </div>

                    <div class="zg-tabular flex shrink-0 items-center gap-2 font-mono text-[11.5px] text-ink-faint">
                      <span>{{ formatDate(doc.lastPublishedAt || doc.updatedAt) }}</span>
                      <span class="opacity-55">·</span>
                      <span>{{ formatWordCount(doc.wordCount) }}</span>
                    </div>
                  </div>

                  <!-- 标题与摘要链接 -->
                  <RouterLink
                    :to="`/notes/${encodeURIComponent(doc.slug)}`"
                    class="home-article-link mt-2.5 flex items-start justify-between gap-4"
                    :style="doc.category ? getHueStyle(doc.category) : undefined"
                  >
                    <div class="min-w-0 flex-1">
                      <h3 class="home-article-title text-[17.5px] font-semibold leading-[1.4] tracking-[-0.02em] text-ink-primary transition-colors">
                        {{ doc.title }}
                      </h3>
                      <p
                        v-if="doc.excerpt"
                        class="mt-1.5 max-w-[66ch] line-clamp-2 text-[13.75px] leading-[1.72] text-ink-secondary"
                      >
                        {{ doc.excerpt }}
                      </p>
                    </div>
                    <ArrowRight
                      :size="16"
                      class="home-article-arrow mt-1.5 shrink-0 text-ink-faint opacity-0 -translate-x-0.5 transition-all duration-150 group-hover:translate-x-1 group-hover:opacity-100"
                    />
                  </RouterLink>

                  <!-- 底部标签行 -->
                  <div
                    v-if="doc.tags && doc.tags.length > 0"
                    class="mt-3.5 flex flex-wrap items-center gap-1.5"
                  >
                    <button
                      v-for="tag in doc.tags"
                      :key="`${doc.id}-tag-${tag}`"
                      type="button"
                      class="home-tag-pill"
                      :style="getHueStyle(tag)"
                      :class="{ 'is-active': isTaxonomyEqual(tag, activeTag) }"
                      @click="handleSelectTag(tag)"
                    >
                      <span class="home-tag-hash">#</span>{{ tag }}
                    </button>
                  </div>
                </article>
              </div>

              <!-- 分页 -->
              <div v-if="articleTotal > PAGE_SIZE" class="mt-8 flex justify-center">
                <NPagination
                  :page="currentPage"
                  :item-count="articleTotal"
                  :page-size="PAGE_SIZE"
                  :page-slot="7"
                  @update:page="handlePageChange"
                />
              </div>
            </template>

            <!-- 空状态：筛选无结果 vs 全站无文章 -->
            <div
              v-else
              class="home-paper-sheet flex flex-col items-center justify-center px-6 py-16 text-center"
            >
              <span class="inline-flex h-11 w-11 items-center justify-center rounded-xl bg-muted text-ink-faint">
                <Tag v-if="hasActiveFilter" :size="19" />
                <FileText v-else :size="20" />
              </span>

              <template v-if="hasActiveFilter">
                <h3 class="mt-4 text-[15px] font-semibold text-ink-primary">未找到匹配的文章</h3>
                <p class="mt-1.5 max-w-[360px] text-[13px] leading-[1.6] text-ink-muted">
                  当前分类或标签组合下暂无已发布文章，可以尝试清除筛选查看全部内容。
                </p>
                <button
                  type="button"
                  class="mt-5 inline-flex h-9 items-center gap-1.5 rounded-control border border-accent-border bg-accent-soft px-4 text-[13px] font-medium text-accent-text cursor-pointer transition-colors hover:bg-[var(--zg-accent-soft-hover)]"
                  @click="handleClearAllFilters"
                >
                  清除筛选
                </button>
              </template>

              <template v-else>
                <h3 class="mt-4 text-[15px] font-semibold text-ink-primary">还没有已发布的文章</h3>
                <p class="mt-1.5 max-w-[360px] text-[13px] leading-[1.6] text-ink-muted">
                  {{
                    authStore.isAuthenticated
                      ? '点击下方按钮创建第一篇笔记，编写并发布后即会出现在这里。'
                      : '站长正在整理内容，请稍后再来看看。'
                  }}
                </p>
                <button
                  v-if="authStore.isAuthenticated"
                  type="button"
                  :disabled="creatingNote"
                  class="mt-5 inline-flex h-9 items-center gap-1.5 rounded-control bg-accent px-4 text-[13px] font-medium text-[var(--zg-text-on-accent)] cursor-pointer transition-colors hover:bg-accent-hover disabled:opacity-50"
                  @click="handleCreateFirstNote"
                >
                  <FilePlus2 :size="14.5" />
                  新建第一篇笔记
                </button>
              </template>
            </div>
          </section>

          <!-- 右侧粘性边栏：高频标签云 + 文章分类 -->
          <aside class="space-y-5 lg:sticky lg:top-[80px]" aria-label="标签与分类导航">
            <TagCloudCard
              :tags="home.tagCloud ?? []"
              :active-tag="activeTag"
              :loading="loading"
              @select="handleSelectTag"
            />

            <CategoryListCard
              :categories="home.articleCategories ?? []"
              :active-category="activeCategory"
              :total-count="home.totalPublishedDocs"
              :loading="loading"
              @select="handleSelectCategory"
            />
          </aside>
        </div>
      </template>
    </div>
  </SiteLayout>
</template>

<style scoped>
.home-masthead-stat {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 30px;
  padding: 0 12px;
  border-radius: 999px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-secondary);
  font-size: 12px;
  font-weight: 500;
  box-shadow: var(--zg-shadow-soft), var(--zg-specular-top);
}

.home-masthead-cta {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 30px;
  padding: 0 12px;
  border-radius: 999px;
  border: 1px solid var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  box-shadow: var(--zg-specular-top);
  transition:
    background-color 140ms var(--zg-ease),
    border-color 140ms var(--zg-ease),
    transform 140ms var(--zg-ease);
}

.home-masthead-cta:hover:not(:disabled) {
  border-color: var(--zg-accent);
  background-color: var(--zg-accent-soft-hover);
  transform: translateY(-1px);
}

.home-masthead-cta:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.home-filter-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 24px;
  padding: 0 9px;
  border-radius: 999px;
  border: 1px solid var(--zg-item-border, var(--zg-accent-border));
  background-color: var(--zg-item-bg, var(--zg-bg-elevated));
  color: var(--zg-item-text, var(--zg-accent-text));
  font-size: 12px;
  font-weight: 550;
  cursor: pointer;
  box-shadow: var(--zg-shadow-soft);
  transition: background-color 130ms var(--zg-ease), border-color 130ms var(--zg-ease);
}

.home-filter-chip:hover {
  border-color: var(--zg-item-solid, var(--zg-accent));
  background-color: var(--zg-item-bg-hover, var(--zg-bg-subtle));
}

.home-paper-sheet {
  border-radius: 18px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-card), var(--zg-specular-top);
  overflow: hidden;
  transition: var(--zg-theme-transition);
}

.home-article-row {
  padding: 20px;
  background-color: transparent;
  transition: background-color 150ms var(--zg-ease);
}

@media (min-width: 640px) {
  .home-article-row {
    padding: 22px 24px;
  }
}

.home-article-row:hover {
  background-color: var(--zg-bg-subtle);
}

.home-article-row:hover .home-article-title,
.home-article-row:hover .home-article-arrow {
  color: var(--zg-item-text, var(--zg-accent-text));
}

.home-cat-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 22px;
  padding: 0 8px;
  border-radius: 6px;
  border: 1px solid var(--zg-item-border, var(--zg-accent-border));
  background-color: var(--zg-item-bg, var(--zg-accent-soft));
  color: var(--zg-item-text, var(--zg-accent-text));
  font-size: 11px;
  font-weight: 580;
  cursor: pointer;
  transition:
    background-color 130ms var(--zg-ease),
    border-color 130ms var(--zg-ease),
    color 130ms var(--zg-ease);
}

.home-cat-pill:hover {
  background-color: var(--zg-item-bg-hover, var(--zg-accent-soft-hover));
  border-color: var(--zg-item-solid, var(--zg-accent));
}

.home-cat-pill.is-active {
  background-color: var(--zg-item-solid, var(--zg-accent));
  border-color: var(--zg-item-solid, var(--zg-accent));
  color: var(--zg-item-on-solid, var(--zg-text-on-accent));
}

.home-tag-pill {
  display: inline-flex;
  align-items: center;
  gap: 1.5px;
  height: 22px;
  padding: 0 8.5px;
  border-radius: 999px;
  border: 1px solid transparent;
  background-color: var(--zg-item-bg, var(--zg-bg-subtle));
  color: var(--zg-text-secondary);
  font-size: 11.5px;
  cursor: pointer;
  transition:
    border-color 130ms var(--zg-ease),
    background-color 130ms var(--zg-ease),
    color 130ms var(--zg-ease);
}

.home-tag-hash {
  color: var(--zg-item-solid, var(--zg-text-faint));
  font-weight: 600;
  transition: color 130ms var(--zg-ease);
}

.home-tag-pill:hover {
  border-color: var(--zg-item-border, var(--zg-accent-border));
  background-color: var(--zg-item-bg-hover, var(--zg-accent-soft));
  color: var(--zg-item-text, var(--zg-accent-text));
}

.home-tag-pill:hover .home-tag-hash {
  color: var(--zg-item-text, var(--zg-accent-text));
}

.home-tag-pill.is-active {
  border-color: var(--zg-item-solid, var(--zg-accent));
  background-color: var(--zg-item-solid, var(--zg-accent));
  color: var(--zg-item-on-solid, var(--zg-text-on-accent));
}

.home-tag-pill.is-active .home-tag-hash {
  color: inherit;
  opacity: 0.82;
}
</style>
