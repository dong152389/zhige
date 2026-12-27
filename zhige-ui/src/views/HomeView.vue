<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter, type LocationQueryRaw } from 'vue-router'
import { NPagination } from 'naive-ui'
import {
  ArrowRight,
  BookOpen,
  FilePlus2,
  FileText,
  Folder,
  FolderTree,
  Layers,
  Lock,
  Search,
  Tag,
  X,
} from 'lucide-vue-next'
import { ApiError } from '@/api/http'
import { createNoteNode } from '@/api/notes'
import { getHomeArticles, getHomeData } from '@/api/site'
import CategoryListCard from '@/components/home/CategoryListCard.vue'
import TagCloudCard from '@/components/home/TagCloudCard.vue'
import SiteLayout from '@/layouts/SiteLayout.vue'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import type { HomeData, RecentDoc } from '@/types/site'
import { toastError, toastSuccess } from '@/utils/feedback'
import { formatDate, formatWordCount, getAvatarInitial } from '@/utils/format'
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
const startReadTarget = computed(() =>
  home.value?.firstDocSlug ? `/notes/${encodeURIComponent(home.value.firstDocSlug)}` : '/notes',
)
const ownerInitial = computed(() => getAvatarInitial(site.value.ownerNickname))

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

function handleSelectTag(tag: string): void {
  const trimmed = tag.trim()
  const nextTag = !trimmed || isTaxonomyEqual(trimmed, activeTag.value) ? '' : trimmed
  void navigateFilter({
    category: activeCategory.value,
    tag: nextTag,
    page: 1,
  })
}

function handleClearCategory(): void {
  void navigateFilter({
    category: '',
    tag: activeTag.value,
    page: 1,
  })
}

function handleClearTag(): void {
  void navigateFilter({
    category: activeCategory.value,
    tag: '',
    page: 1,
  })
}

function handleClearAllFilters(): void {
  void navigateFilter({ page: 1 })
}

async function handlePageChange(page: number): Promise<void> {
  await navigateFilter({
    category: activeCategory.value,
    tag: activeTag.value,
    page,
  })
  articlesSectionRef.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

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
  <SiteLayout v-slot="{ openSearch }">
    <!-- 极简精致 Hero -->
    <section class="home-hero border-b border-line-subtle">
      <div class="mx-auto max-w-[1200px] px-4 py-12 sm:px-6 sm:py-16">
        <div class="mx-auto flex max-w-[680px] flex-col items-center text-center">
          <!-- 作者与统计微徽标 -->
          <div class="mb-5 inline-flex items-center gap-2.5 rounded-full border border-line bg-elevated/85 px-3 py-1.5 text-[12.5px] text-ink-secondary shadow-soft backdrop-blur-sm">
            <span class="inline-flex h-5 w-5 items-center justify-center overflow-hidden rounded-full bg-accent-soft text-[10.5px] font-semibold text-accent-text">
              <img
                v-if="site.ownerAvatarUrl"
                :src="site.ownerAvatarUrl"
                :alt="site.ownerNickname"
                class="h-full w-full object-cover"
              />
              <template v-else>{{ ownerInitial }}</template>
            </span>
            <span class="font-medium text-ink-primary">{{ site.ownerNickname }}</span>
            <span class="text-ink-faint">·</span>
            <span class="font-mono text-[12px] text-ink-muted">
              {{ home ? `${home.totalPublishedDocs} 篇笔记` : '个人知识库' }}
            </span>
          </div>

          <h1 class="text-[clamp(1.9rem,4vw,2.75rem)] font-bold leading-[1.15] tracking-[-0.032em] text-ink-primary">
            {{ site.title }}
          </h1>

          <p class="mt-3.5 max-w-[540px] text-[15.5px] leading-[1.7] text-ink-secondary sm:text-[16.5px]">
            {{ site.tagline || '记录思考、工程实践与系统设计笔记。' }}
          </p>

          <p
            v-if="site.ownerBio"
            class="mt-2 max-w-[480px] text-[13px] leading-[1.6] text-ink-muted"
          >
            {{ site.ownerBio }}
          </p>

          <!-- 操作按钮组 -->
          <div class="mt-7 flex flex-wrap items-center justify-center gap-3">
            <RouterLink
              :to="startReadTarget"
              class="inline-flex h-10 items-center gap-2 rounded-control bg-accent px-5 text-[14px] font-semibold text-[var(--zg-text-on-accent)] shadow-soft transition-colors hover:bg-accent-hover"
            >
              <BookOpen :size="15.5" :stroke-width="2" />
              开始阅读
              <ArrowRight :size="15" />
            </RouterLink>

            <button
              type="button"
              class="inline-flex h-10 items-center gap-2 rounded-control border border-line bg-elevated px-4 text-[13.5px] font-medium text-ink-secondary transition-colors cursor-pointer hover:border-line-strong hover:text-ink-primary"
              @click="openSearch"
            >
              <Search :size="14.5" />
              搜索笔记
              <kbd class="ml-1 rounded border border-line bg-subtle px-1.5 py-0.5 font-mono text-[10.5px] text-ink-faint">
                Ctrl K
              </kbd>
            </button>

            <button
              v-if="authStore.isAuthenticated"
              type="button"
              :disabled="creatingNote"
              class="inline-flex h-10 items-center gap-1.5 rounded-control border border-accent-border bg-accent-soft px-4 text-[13.5px] font-medium text-accent-text transition-colors cursor-pointer hover:bg-[var(--zg-accent-soft-hover)] disabled:opacity-50"
              @click="handleCreateFirstNote"
            >
              <FilePlus2 :size="15" />
              写一篇新笔记
            </button>
          </div>
        </div>
      </div>
    </section>

    <!-- 主内容区域：现代双栏编辑博客布局 -->
    <div class="mx-auto max-w-[1200px] px-4 py-10 sm:px-6 sm:py-12">
      <!-- 错误态 -->
      <div
        v-if="errorMessage && !loading"
        class="rounded-card border border-[var(--zg-callout-danger-border)] bg-[var(--zg-callout-danger-bg)] px-6 py-10 text-center"
      >
        <p class="text-[14px] text-[var(--zg-callout-danger-title)]">{{ errorMessage }}</p>
        <button
          type="button"
          class="mt-4 inline-flex h-9 items-center rounded-control border border-line bg-elevated px-4 text-[13px] font-medium text-ink-primary cursor-pointer hover:border-line-strong"
          @click="loadHomeAndArticles"
        >
          重新加载
        </button>
      </div>

      <!-- 首次加载骨架 -->
      <div
        v-else-if="loading && !home"
        class="grid grid-cols-1 items-start gap-8 lg:grid-cols-[minmax(0,1fr)_316px]"
      >
        <div class="space-y-4">
          <div class="h-7 w-32 rounded bg-subtle animate-pulse" />
          <div
            v-for="n in 4"
            :key="n"
            class="h-[118px] rounded-card border border-line bg-subtle animate-pulse"
          />
        </div>
        <div class="space-y-5">
          <div class="h-[190px] rounded-card border border-line bg-subtle animate-pulse" />
          <div class="h-[220px] rounded-card border border-line bg-subtle animate-pulse" />
        </div>
      </div>

      <div
        v-else-if="home"
        class="grid grid-cols-1 items-start gap-8 lg:grid-cols-[minmax(0,1fr)_316px]"
      >
        <!-- 左主列：文章流 -->
        <section ref="articlesSectionRef" class="min-w-0 scroll-mt-[76px]">
          <div class="mb-5 flex flex-wrap items-end justify-between gap-3">
            <div class="min-w-0">
              <h2 class="truncate text-[18px] font-semibold tracking-tight text-ink-primary">
                {{ sectionHeading }}
              </h2>
              <p class="mt-0.5 text-[13px] text-ink-muted">{{ sectionSubtitle }}</p>
            </div>
            <span v-if="!hasActiveFilter && home.totalPublishedDocs > 0" class="font-mono text-[12px] text-ink-faint">
              {{ home.totalPublishedDocs }} 篇已发布
            </span>
          </div>

          <!-- 当前激活筛选条 -->
          <div
            v-if="hasActiveFilter"
            class="mb-4 flex flex-wrap items-center justify-between gap-2.5 rounded-card border border-accent-border bg-accent-soft px-3.5 py-2.5"
          >
            <div class="flex flex-wrap items-center gap-2">
              <span class="text-[12px] font-medium text-ink-secondary">当前筛选：</span>

              <button
                v-if="activeCategory"
                type="button"
                class="home-filter-chip"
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
                title="移除标签筛选"
                @click="handleClearTag"
              >
                <Tag :size="11.5" />
                <span>标签：#{{ activeTag }}</span>
                <X :size="11.5" class="opacity-70" />
              </button>
            </div>

            <div class="flex shrink-0 items-center gap-3">
              <span class="font-mono text-[11.5px] text-ink-muted">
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
            class="rounded-card border border-[var(--zg-callout-danger-border)] bg-[var(--zg-callout-danger-bg)] px-6 py-8 text-center"
          >
            <p class="text-[13.5px] text-[var(--zg-callout-danger-title)]">{{ articlesError }}</p>
            <button
              type="button"
              class="mt-3.5 inline-flex h-8 items-center rounded-control border border-line bg-elevated px-3.5 text-[12.5px] font-medium text-ink-primary cursor-pointer hover:border-line-strong"
              @click="loadArticles"
            >
              重试
            </button>
          </div>

          <!-- 筛选/翻页加载骨架 -->
          <div v-else-if="articlesLoading && articles.length === 0" class="space-y-3">
            <div
              v-for="n in 4"
              :key="n"
              class="h-[118px] rounded-card border border-line bg-subtle animate-pulse"
            />
          </div>

          <!-- 文章卡片流 -->
          <template v-else-if="articles.length > 0">
            <div
              class="space-y-3 transition-opacity duration-150"
              :class="{ 'opacity-60 pointer-events-none': articlesLoading }"
            >
              <article
                v-for="doc in articles"
                :key="doc.id"
                class="home-article-card group"
              >
                <!-- 顶部元信息栏：分类 pill + 目录路径 + 私密标记 + 日期/字数 -->
                <div class="flex flex-wrap items-center justify-between gap-x-3 gap-y-1.5 text-[12px] text-ink-faint">
                  <div class="flex flex-wrap items-center gap-1.5">
                    <button
                      v-if="doc.category"
                      type="button"
                      class="home-cat-pill"
                      :class="{ 'is-active': isTaxonomyEqual(doc.category, activeCategory) }"
                      @click="handleSelectCategory(doc.category)"
                    >
                      <Layers :size="11" />
                      <span>{{ doc.category }}</span>
                    </button>

                    <span v-if="doc.parentPath.length > 0" class="inline-flex items-center gap-1">
                      <template v-for="(seg, idx) in doc.parentPath" :key="`${doc.id}-p-${idx}`">
                        <span class="rounded bg-subtle px-1.5 py-0.5 text-[11px] text-ink-muted">
                          {{ seg }}
                        </span>
                        <span v-if="idx < doc.parentPath.length - 1" class="opacity-50">/</span>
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

                  <div class="flex shrink-0 items-center gap-2 font-mono text-[11.5px] text-ink-faint">
                    <span>{{ formatDate(doc.lastPublishedAt || doc.updatedAt) }}</span>
                    <span>·</span>
                    <span>{{ formatWordCount(doc.wordCount) }}</span>
                  </div>
                </div>

                <!-- 标题与摘要链接 -->
                <RouterLink
                  :to="`/notes/${encodeURIComponent(doc.slug)}`"
                  class="mt-2.5 flex items-start justify-between gap-4"
                >
                  <div class="min-w-0 flex-1">
                    <h3 class="text-[16.5px] font-semibold leading-[1.42] tracking-tight text-ink-primary transition-colors group-hover:text-accent-text">
                      {{ doc.title }}
                    </h3>
                    <p
                      v-if="doc.excerpt"
                      class="mt-1.5 line-clamp-2 text-[13.5px] leading-[1.68] text-ink-secondary"
                    >
                      {{ doc.excerpt }}
                    </p>
                  </div>
                  <ArrowRight
                    :size="15.5"
                    class="mt-1 shrink-0 text-ink-faint opacity-0 transition-all duration-150 group-hover:translate-x-0.5 group-hover:text-accent-text group-hover:opacity-100"
                  />
                </RouterLink>

                <!-- 底部标签行 -->
                <div
                  v-if="doc.tags && doc.tags.length > 0"
                  class="mt-3 flex flex-wrap items-center gap-1.5"
                >
                  <button
                    v-for="tag in doc.tags"
                    :key="`${doc.id}-tag-${tag}`"
                    type="button"
                    class="home-tag-pill"
                    :class="{ 'is-active': isTaxonomyEqual(tag, activeTag) }"
                    @click="handleSelectTag(tag)"
                  >
                    <span class="opacity-55">#</span>{{ tag }}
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
            class="flex flex-col items-center justify-center rounded-card border border-dashed border-line-strong bg-subtle/50 px-6 py-16 text-center"
          >
            <span class="inline-flex h-11 w-11 items-center justify-center rounded-card bg-muted text-ink-faint">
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

        <!-- 右侧粘性边栏：高频标签云 + 文章分类 + 目录导览 -->
        <aside class="space-y-5 lg:sticky lg:top-[76px]" aria-label="标签与分类导航">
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

          <!-- 紧凑目录导览卡片 -->
          <section
            v-if="home.topCategories.length > 0"
            class="home-side-card"
            aria-label="目录导览"
          >
            <header class="home-side-header">
              <div class="flex min-w-0 items-center gap-2">
                <span class="home-side-icon">
                  <FolderTree :size="13.5" :stroke-width="2" />
                </span>
                <h2 class="text-[13.5px] font-semibold tracking-tight text-ink-primary">目录导览</h2>
              </div>
              <RouterLink
                to="/notes"
                class="inline-flex items-center gap-0.5 text-[11.5px] font-medium text-accent-text transition-colors hover:text-accent-hover"
              >
                全部
                <ArrowRight :size="11.5" />
              </RouterLink>
            </header>

            <ul class="space-y-0.5 p-2">
              <li v-for="cat in home.topCategories" :key="cat.id">
                <RouterLink
                  :to="cat.firstDocSlug ? `/notes/${encodeURIComponent(cat.firstDocSlug)}` : '/notes'"
                  class="home-dir-link group"
                >
                  <span class="flex min-w-0 items-center gap-2.5">
                    <Folder
                      v-if="cat.nodeType === 'GROUP'"
                      :size="14"
                      class="shrink-0 text-ink-faint transition-colors group-hover:text-accent-text"
                    />
                    <FileText
                      v-else
                      :size="14"
                      class="shrink-0 text-ink-faint transition-colors group-hover:text-accent-text"
                    />
                    <span class="truncate text-[13px] text-ink-secondary transition-colors group-hover:text-ink-primary">
                      {{ cat.title }}
                    </span>
                  </span>
                  <span class="rounded-full bg-muted px-2 py-0.5 font-mono text-[10.5px] font-medium text-ink-muted shrink-0">
                    {{ cat.docCount }}
                  </span>
                </RouterLink>
              </li>
            </ul>
          </section>
        </aside>
      </div>
    </div>
  </SiteLayout>
</template>

<style scoped>
.home-hero {
  background-image: var(--zg-hero-glow), radial-gradient(var(--zg-grid-dot) 1px, transparent 1px);
  background-size: 100% 100%, 24px 24px;
  background-position: top center, center;
}

.home-filter-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 24px;
  padding: 0 9px;
  border-radius: 999px;
  border: 1px solid var(--zg-accent-border);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-accent-text);
  font-size: 12px;
  font-weight: 550;
  cursor: pointer;
  transition: background-color 130ms var(--zg-ease), border-color 130ms var(--zg-ease);
}

.home-filter-chip:hover {
  border-color: var(--zg-accent);
  background-color: var(--zg-bg-subtle);
}

.home-article-card {
  padding: 18px 20px;
  border-radius: var(--zg-radius-lg);
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-soft);
  transition:
    border-color 150ms var(--zg-ease),
    box-shadow 150ms var(--zg-ease),
    background-color 150ms var(--zg-ease);
}

.home-article-card:hover {
  border-color: var(--zg-border-strong);
  box-shadow: var(--zg-shadow-card);
}

.home-cat-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 21px;
  padding: 0 7.5px;
  border-radius: 6px;
  border: 1px solid var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-size: 11px;
  font-weight: 560;
  cursor: pointer;
  transition: background-color 130ms var(--zg-ease), border-color 130ms var(--zg-ease),
    color 130ms var(--zg-ease);
}

.home-cat-pill:hover {
  background-color: var(--zg-accent-soft-hover);
  border-color: var(--zg-accent);
}

.home-cat-pill.is-active {
  background-color: var(--zg-accent);
  border-color: var(--zg-accent);
  color: var(--zg-text-on-accent);
}

.home-tag-pill {
  display: inline-flex;
  align-items: center;
  gap: 1px;
  height: 22px;
  padding: 0 8px;
  border-radius: 999px;
  border: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-muted);
  font-size: 11.5px;
  cursor: pointer;
  transition:
    border-color 130ms var(--zg-ease),
    background-color 130ms var(--zg-ease),
    color 130ms var(--zg-ease);
}

.home-tag-pill:hover {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.home-tag-pill.is-active {
  border-color: var(--zg-accent);
  background-color: var(--zg-accent);
  color: var(--zg-text-on-accent);
}

.home-side-card {
  border-radius: var(--zg-radius-lg);
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-soft);
  overflow: hidden;
}

.home-side-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 12px 16px;
  border-bottom: 1px solid var(--zg-border-subtle);
}

.home-side-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 6px;
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.home-dir-link {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  height: 34px;
  padding: 0 10px;
  border-radius: var(--zg-radius-md);
  transition: background-color 130ms var(--zg-ease);
}

.home-dir-link:hover {
  background-color: var(--zg-bg-hover);
}
</style>
