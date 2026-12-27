<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { NAlert, NButton, NInput, NPagination } from 'naive-ui'
import {
  ArrowRight,
  BookOpen,
  Clock,
  Eye,
  FileText,
  Flame,
  Heart,
  Layers,
  Lock,
  RefreshCw,
  Search,
  Sparkles,
  Star,
} from 'lucide-vue-next'
import PlazaLayout from '@/layouts/PlazaLayout.vue'
import { getHealth } from '@/api/health'
import { ApiError } from '@/api/http'
import { listPlazaBooks } from '@/api/plaza'
import { useAuthStore } from '@/stores/auth'
import { BOOK_CATEGORY_LABELS, BOOK_CATEGORY_OPTIONS } from '@/types/kb'
import type { PlazaBook, PlazaSort } from '@/types/plaza'
import { getAvatarInitial } from '@/utils/format'
import { formatCompactCount, formatRelativeTime, isSafeMediaUrl } from '@/utils/kb'

type HealthState = 'checking' | 'online' | 'offline'

const authStore = useAuthStore()
const plazaLayoutRef = ref<InstanceType<typeof PlazaLayout> | null>(null)

// 后端健康检查
const healthState = ref<HealthState>('checking')
const healthDetail = ref('正在探测后端服务...')

// 发现广场筛选、排序与分页
const selectedCategory = ref<string>('')
const selectedSort = ref<PlazaSort>('featured')
const keywordInput = ref('')
const appliedKeyword = ref('')
const currentPage = ref(1)
const pageSize = 12

const loading = ref(false)
const loadError = ref('')
const books = ref<PlazaBook[]>([])
const total = ref(0)
const failedCoverIds = ref<Set<string>>(new Set())
const failedAvatarIds = ref<Set<string>>(new Set())

let requestSeq = 0
let keywordTimer: number | null = null

const sortOptions: Array<{ value: PlazaSort; label: string; icon: typeof Sparkles }> = [
  { value: 'featured', label: '推荐精选', icon: Sparkles },
  { value: 'hot', label: '最多人气', icon: Flame },
  { value: 'latest', label: '最近更新', icon: Clock },
]

const categoryOptions = computed(() => [
  { label: '全部', value: '' },
  ...BOOK_CATEGORY_OPTIONS,
])

const hasActiveFilters = computed(
  () => Boolean(selectedCategory.value || appliedKeyword.value.trim()),
)

const pillars = [
  {
    icon: Sparkles,
    title: '统一高质感排版',
    desc: '平台严格把控视觉体系，告别繁杂自定义 CSS。亮色纸感与深邃暗黑双主题开箱即用。',
  },
  {
    icon: Layers,
    title: '冷热分离灵活目录',
    desc: '目录树与大正文表物理拆分，支持文档/分组/外链最大 4 级嵌套与草稿发布彻底分离。',
  },
  {
    icon: Lock,
    title: '边界清晰的检索与权限',
    desc: '全站与库内 Ctrl+K 检索统一经由后端鉴权代理，绝不暴露私有或加密知识库内容。',
  },
]

function openGlobalSearch(): void {
  plazaLayoutRef.value?.openSearch()
}

function getSafeCover(book: PlazaBook): string {
  if (failedCoverIds.value.has(book.id)) return ''
  return isSafeMediaUrl(book.coverUrl) ? book.coverUrl.trim() : ''
}

function getSafeAvatar(book: PlazaBook): string {
  if (failedAvatarIds.value.has(book.id)) return ''
  return isSafeMediaUrl(book.ownerAvatarUrl) ? book.ownerAvatarUrl.trim() : ''
}

function markCoverFailed(bookId: string): void {
  const next = new Set(failedCoverIds.value)
  next.add(bookId)
  failedCoverIds.value = next
}

function markAvatarFailed(bookId: string): void {
  const next = new Set(failedAvatarIds.value)
  next.add(bookId)
  failedAvatarIds.value = next
}

function bookReaderPath(book: PlazaBook): string {
  return `/@${encodeURIComponent(book.ownerUsername)}/${encodeURIComponent(book.slug)}`
}

function authorProfilePath(username: string): string {
  return `/@${encodeURIComponent(username)}`
}

async function checkBackendHealth(): Promise<void> {
  healthState.value = 'checking'
  healthDetail.value = '正在检测 /api/health...'
  try {
    const payload = await getHealth()
    const statusText = typeof payload?.status === 'string' ? payload.status.toUpperCase() : 'UP'
    healthState.value = statusText === 'UP' || statusText === 'OK' ? 'online' : 'offline'
    healthDetail.value =
      healthState.value === 'online'
        ? `后端服务在线 (${payload?.app ?? 'zhige-api'} · ${statusText})`
        : `后端返回异常状态 (${statusText})`
  } catch {
    healthState.value = 'offline'
    healthDetail.value = '后端未连接（请检查服务状态后重试）'
  }
}

async function fetchBooks(): Promise<void> {
  const seq = ++requestSeq
  loading.value = true
  loadError.value = ''

  try {
    const result = await listPlazaBooks({
      page: currentPage.value,
      size: pageSize,
      category: selectedCategory.value || undefined,
      sort: selectedSort.value,
      keyword: appliedKeyword.value || undefined,
    })
    if (seq !== requestSeq) return
    books.value = result.records
    total.value = result.total
  } catch (error: unknown) {
    if (seq !== requestSeq) return
    loadError.value = error instanceof ApiError ? error.message : '加载发现广场失败，请稍后重试'
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

function selectCategory(value: string): void {
  if (selectedCategory.value === value) return
  selectedCategory.value = value
  currentPage.value = 1
  void fetchBooks()
}

function selectSort(sort: PlazaSort): void {
  if (selectedSort.value === sort) return
  selectedSort.value = sort
  currentPage.value = 1
  void fetchBooks()
}

function triggerKeywordSearch(): void {
  if (keywordTimer !== null) {
    window.clearTimeout(keywordTimer)
    keywordTimer = null
  }
  const next = keywordInput.value.trim()
  if (next === appliedKeyword.value && currentPage.value === 1) {
    void fetchBooks()
    return
  }
  appliedKeyword.value = next
  currentPage.value = 1
  void fetchBooks()
}

function clearFilters(): void {
  if (keywordTimer !== null) {
    window.clearTimeout(keywordTimer)
    keywordTimer = null
  }
  selectedCategory.value = ''
  keywordInput.value = ''
  appliedKeyword.value = ''
  currentPage.value = 1
  void fetchBooks()
}

function handlePageChange(page: number): void {
  currentPage.value = page
  void fetchBooks()
  const sectionEl = document.getElementById('plaza-catalog')
  sectionEl?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

watch(keywordInput, (val) => {
  if (keywordTimer !== null) {
    window.clearTimeout(keywordTimer)
    keywordTimer = null
  }
  const next = val.trim()
  if (next === appliedKeyword.value) return
  keywordTimer = window.setTimeout(() => {
    keywordTimer = null
    appliedKeyword.value = next
    currentPage.value = 1
    void fetchBooks()
  }, 300)
})

onMounted(() => {
  void checkBackendHealth()
  void fetchBooks()
})

onBeforeUnmount(() => {
  if (keywordTimer !== null) {
    window.clearTimeout(keywordTimer)
    keywordTimer = null
  }
  requestSeq += 1
})
</script>

<template>
  <PlazaLayout ref="plazaLayoutRef">
    <!-- Hero 区域 -->
    <section class="relative overflow-hidden border-b border-line-subtle zg-dot-bg">
      <div class="pointer-events-none absolute inset-0" style="background: var(--zg-hero-glow)" />

      <div class="relative mx-auto max-w-[1280px] px-4 py-14 sm:px-6 sm:py-20">
        <div class="mx-auto max-w-[740px] text-center">
          <!-- 实时后端健康状态徽章 -->
          <div class="mb-5 flex justify-center">
            <button
              type="button"
              class="inline-flex items-center gap-2 rounded-full border border-line bg-elevated/90 px-3.5 py-1.5 text-[12px] font-medium text-ink-secondary shadow-soft transition-colors hover:border-line-strong cursor-pointer"
              :title="healthDetail"
              @click="checkBackendHealth"
            >
              <span
                class="h-2 w-2 shrink-0 rounded-full"
                :class="{
                  'bg-[var(--zg-status-ok)]': healthState === 'online',
                  'bg-[var(--zg-status-warn)] animate-pulse': healthState === 'checking',
                  'bg-ink-faint': healthState === 'offline',
                }"
              />
              <span>{{ healthDetail }}</span>
              <RefreshCw
                :size="12"
                class="text-ink-faint"
                :class="{ 'animate-spin': healthState === 'checking' }"
              />
            </button>
          </div>

          <h1
            class="text-[clamp(2rem,4.4vw,3.1rem)] font-bold leading-[1.15] tracking-[-0.035em] text-ink-primary"
          >
            让每一份技术文档，都拥有
            <span class="text-accent-text">出版级阅读质感</span>
          </h1>

          <p class="mx-auto mt-4 max-w-[580px] text-[15px] leading-[1.72] text-ink-secondary">
            知阁是面向创作者的多租户云端知识库平台：工作台轻松编排多级目录与草稿发布，阅读端自动呈现现代三栏技术文档站体验。
          </p>

          <!-- 快捷 Ctrl+K 全站全文检索触发条 -->
          <div class="mx-auto mt-7 max-w-[480px]">
            <button
              type="button"
              class="group flex h-[44px] w-full items-center gap-3 rounded-xl border border-line-strong bg-elevated/95 px-4 text-left text-[13.5px] text-ink-muted shadow-card transition-all hover:border-accent-border cursor-pointer"
              @click="openGlobalSearch"
            >
              <Search :size="16" class="shrink-0 text-accent-text" />
              <span class="flex-1 truncate">实时检索全站公开知识库文档...</span>
              <span class="inline-flex shrink-0 items-center gap-1">
                <kbd class="rounded border border-line bg-subtle px-1.5 py-0.5 font-mono text-[10.5px] text-ink-faint">
                  Ctrl
                </kbd>
                <kbd class="rounded border border-line bg-subtle px-1.5 py-0.5 font-mono text-[10.5px] text-ink-faint">
                  K
                </kbd>
              </span>
            </button>
          </div>

          <div class="mt-6 flex flex-wrap items-center justify-center gap-3">
            <RouterLink
              :to="authStore.isAuthenticated ? '/workspace' : '/register'"
              class="inline-flex h-10 items-center gap-2 rounded-control bg-accent px-5 text-[14px] font-semibold text-[var(--zg-text-on-accent)] shadow-soft transition-colors hover:bg-accent-hover"
            >
              <BookOpen :size="16" />
              {{ authStore.isAuthenticated ? '进入个人工作台' : '开始免费创作' }}
              <ArrowRight :size="15" />
            </RouterLink>

            <a
              href="#plaza-catalog"
              class="inline-flex h-10 items-center gap-2 rounded-control border border-line-strong bg-elevated px-5 text-[14px] font-medium text-ink-primary shadow-soft transition-colors hover:bg-[var(--zg-bg-hover)]"
            >
              浏览公开知识库
            </a>
          </div>
        </div>
      </div>
    </section>

    <!-- 实时发现广场目录 -->
    <section id="plaza-catalog" class="mx-auto max-w-[1280px] scroll-mt-[72px] px-4 py-12 sm:px-6">
      <div class="mb-6 flex flex-col gap-4 border-b border-line-subtle pb-5">
        <div class="flex flex-col gap-3 md:flex-row md:items-end md:justify-between">
          <div>
            <div class="flex items-center gap-2.5">
              <h2 class="text-[20px] font-semibold tracking-tight text-ink-primary">发现广场</h2>
              <span
                class="rounded-full bg-accent-soft px-2.5 py-0.5 font-mono text-[11.5px] font-medium text-accent-text"
              >
                {{ total }} 个公开库
              </span>
            </div>
            <p class="mt-1 text-[13px] text-ink-muted">
              探索社区创作者公开发布的高质量知识库与技术专栏
            </p>
          </div>

          <div class="flex flex-wrap items-center gap-2.5">
            <!-- 关键词筛选 -->
            <NInput
              v-model:value="keywordInput"
              placeholder="筛选知识库名称或简介..."
              clearable
              size="small"
              class="w-full sm:w-[220px]"
              @keydown.enter="triggerKeywordSearch"
              @clear="triggerKeywordSearch"
            >
              <template #prefix>
                <Search :size="13.5" class="text-ink-faint" />
              </template>
            </NInput>

            <!-- 排序切换 -->
            <div
              class="inline-flex rounded-control border border-line bg-subtle p-0.5"
              role="tablist"
              aria-label="排序方式"
            >
              <button
                v-for="opt in sortOptions"
                :key="opt.value"
                type="button"
                role="tab"
                :aria-selected="selectedSort === opt.value"
                class="inline-flex h-[28px] items-center gap-1 rounded-[6px] px-2.5 text-[12px] font-medium transition-all cursor-pointer"
                :class="
                  selectedSort === opt.value
                    ? 'bg-elevated text-accent-text shadow-soft'
                    : 'text-ink-secondary hover:text-ink-primary'
                "
                @click="selectSort(opt.value)"
              >
                <component :is="opt.icon" :size="12.5" />
                <span>{{ opt.label }}</span>
              </button>
            </div>
          </div>
        </div>

        <!-- 分类筛选 pills -->
        <div class="flex flex-wrap items-center gap-1.5" role="tablist" aria-label="分类筛选">
          <button
            v-for="cat in categoryOptions"
            :key="cat.value || 'all'"
            type="button"
            role="tab"
            :aria-selected="selectedCategory === cat.value"
            class="rounded-full px-3 py-1 text-[12.5px] font-medium transition-colors cursor-pointer"
            :class="
              selectedCategory === cat.value
                ? 'bg-accent text-[var(--zg-text-on-accent)]'
                : 'border border-line bg-elevated text-ink-secondary hover:border-line-strong hover:text-ink-primary'
            "
            @click="selectCategory(cat.value)"
          >
            {{ cat.label }}
          </button>
        </div>
      </div>

      <!-- 错误提示 -->
      <NAlert v-if="loadError" type="error" :show-icon="true" class="mb-6">
        <div class="flex flex-wrap items-center justify-between gap-2">
          <span>{{ loadError }}</span>
          <NButton size="tiny" secondary @click="fetchBooks">重试</NButton>
        </div>
      </NAlert>

      <!-- 加载骨架 -->
      <div
        v-if="loading && books.length === 0"
        class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3"
      >
        <div
          v-for="idx in 6"
          :key="idx"
          class="flex flex-col overflow-hidden rounded-card border border-line bg-elevated animate-pulse"
        >
          <div class="h-32 w-full bg-muted/60" />
          <div class="space-y-3 p-5">
            <div class="flex items-center justify-between">
              <div class="h-4 w-16 rounded-full bg-muted" />
              <div class="h-4 w-14 rounded-full bg-muted" />
            </div>
            <div class="h-4 w-3/4 rounded bg-muted" />
            <div class="h-3 w-full rounded bg-muted" />
            <div class="h-3 w-2/3 rounded bg-muted" />
            <div class="flex items-center justify-between border-t border-line-subtle pt-3">
              <div class="h-4 w-24 rounded bg-muted" />
              <div class="h-3 w-20 rounded bg-muted" />
            </div>
          </div>
        </div>
      </div>

      <!-- 空态 -->
      <div
        v-else-if="!loading && !loadError && books.length === 0"
        class="flex flex-col items-center justify-center rounded-card border border-dashed border-line-strong bg-subtle/50 px-6 py-20 text-center"
      >
        <span
          class="inline-flex h-12 w-12 items-center justify-center rounded-card bg-accent-soft text-accent-text"
        >
          <Search v-if="hasActiveFilters" :size="21" />
          <BookOpen v-else :size="21" />
        </span>

        <template v-if="hasActiveFilters">
          <h3 class="mt-4 text-[16px] font-semibold text-ink-primary">未找到匹配的公开知识库</h3>
          <p class="mt-1.5 max-w-[400px] text-[13.5px] leading-[1.6] text-ink-muted">
            当前筛选条件下暂无结果，可以尝试切换分类或清除关键词重新浏览。
          </p>
          <NButton class="mt-5" size="small" secondary @click="clearFilters">
            清除筛选条件
          </NButton>
        </template>

        <template v-else>
          <h3 class="mt-4 text-[16px] font-semibold text-ink-primary">发现广场还没有公开知识库</h3>
          <p class="mt-1.5 max-w-[420px] text-[13.5px] leading-[1.6] text-ink-muted">
            创建你的第一个知识库，将可见性设为「公开」并开启「展示在发现广场」，即可成为首批公开创作者。
          </p>
          <RouterLink
            :to="authStore.isAuthenticated ? '/workspace' : '/register'"
            class="mt-5 inline-flex h-9 items-center gap-1.5 rounded-control bg-accent px-4 text-[13px] font-medium text-[var(--zg-text-on-accent)] transition-colors hover:bg-accent-hover"
          >
            {{ authStore.isAuthenticated ? '前往工作台创建' : '注册并创建知识库' }}
            <ArrowRight :size="14" />
          </RouterLink>
        </template>
      </div>

      <!-- 知识库卡片网格 -->
      <div
        v-else
        class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3 transition-opacity"
        :class="{ 'opacity-70': loading }"
      >
        <article
          v-for="book in books"
          :key="book.id"
          class="group relative flex flex-col overflow-hidden rounded-card border border-line bg-elevated shadow-soft transition-all hover:border-accent-border hover:shadow-card"
        >
          <!-- 封面区域（点击跳转阅读端） -->
          <RouterLink
            :to="bookReaderPath(book)"
            class="relative block aspect-[16/8] w-full overflow-hidden border-b border-line-subtle bg-subtle"
          >
            <img
              v-if="getSafeCover(book)"
              :src="getSafeCover(book)"
              :alt="book.name"
              class="h-full w-full object-cover transition-transform duration-300 group-hover:scale-[1.03]"
              @error="markCoverFailed(book.id)"
            />
            <div
              v-else
              class="flex h-full w-full items-center justify-center zg-dot-bg text-accent-text/50"
            >
              <BookOpen :size="28" :stroke-width="1.45" />
            </div>

            <div class="absolute left-3 right-3 top-3 flex items-center justify-between gap-2">
              <span
                class="inline-flex items-center rounded-full border border-line-subtle bg-elevated/90 px-2.5 py-0.5 text-[11px] font-medium text-ink-secondary backdrop-blur-sm"
              >
                {{ BOOK_CATEGORY_LABELS[book.category] || '其他' }}
              </span>

              <span
                v-if="book.isFeatured"
                class="inline-flex items-center gap-1 rounded-full bg-accent px-2.5 py-0.5 text-[11px] font-semibold text-[var(--zg-text-on-accent)] shadow-soft"
              >
                <Sparkles :size="11" />
                精选推荐
              </span>
            </div>
          </RouterLink>

          <div class="flex flex-1 flex-col p-5">
            <RouterLink
              :to="bookReaderPath(book)"
              class="block truncate text-[15.5px] font-semibold tracking-tight text-ink-primary transition-colors group-hover:text-accent-text"
            >
              {{ book.name }}
            </RouterLink>

            <RouterLink :to="bookReaderPath(book)" class="mt-2 block flex-1">
              <p class="line-clamp-2 min-h-[42px] text-[13px] leading-[1.6] text-ink-muted">
                {{ book.description || '作者尚未填写知识库简介。' }}
              </p>
            </RouterLink>

            <!-- 指标统计 -->
            <div class="mt-4 flex items-center gap-3.5 text-[12px] text-ink-faint">
              <span class="inline-flex items-center gap-1" title="已发布文档数">
                <FileText :size="12.5" />
                {{ formatCompactCount(book.docCount) }}
              </span>
              <span class="inline-flex items-center gap-1" title="点赞数">
                <Heart :size="12.5" :class="{ 'text-[var(--zg-callout-danger-title)]': book.liked }" :fill="book.liked ? 'currentColor' : 'none'" />
                {{ formatCompactCount(book.likeCount) }}
              </span>
              <span class="inline-flex items-center gap-1" title="收藏数">
                <Star :size="12.5" :class="{ 'text-[var(--zg-status-warn)]': book.starred }" :fill="book.starred ? 'currentColor' : 'none'" />
                {{ formatCompactCount(book.starCount) }}
              </span>
              <span class="inline-flex items-center gap-1" title="浏览量">
                <Eye :size="12.5" />
                {{ formatCompactCount(book.viewCount) }}
              </span>
            </div>

            <!-- 底部作者与更新时间 -->
            <div class="mt-3.5 flex items-center justify-between gap-2 border-t border-line-subtle pt-3 text-[12px]">
              <RouterLink
                :to="authorProfilePath(book.ownerUsername)"
                class="inline-flex min-w-0 items-center gap-1.5 text-ink-secondary transition-colors hover:text-accent-text"
              >
                <span
                  class="inline-flex h-5 w-5 shrink-0 items-center justify-center overflow-hidden rounded-full border border-accent-border bg-accent-soft text-[10px] font-semibold text-accent-text"
                >
                  <img
                    v-if="getSafeAvatar(book)"
                    :src="getSafeAvatar(book)"
                    :alt="book.ownerNickname || book.ownerUsername"
                    class="h-full w-full object-cover"
                    @error="markAvatarFailed(book.id)"
                  />
                  <span v-else>{{ getAvatarInitial(book.ownerNickname || book.ownerUsername) }}</span>
                </span>
                <span class="truncate font-mono text-[11.5px]">@{{ book.ownerUsername }}</span>
              </RouterLink>

              <span class="shrink-0 text-[11.5px] text-ink-faint">
                {{ formatRelativeTime(book.updatedAt) }}
              </span>
            </div>
          </div>
        </article>
      </div>

      <!-- 分页 -->
      <div v-if="total > pageSize" class="mt-8 flex justify-center">
        <NPagination
          :page="currentPage"
          :page-size="pageSize"
          :item-count="total"
          @update:page="handlePageChange"
        />
      </div>

      <!-- 全站快捷检索提示条 -->
      <button
        type="button"
        class="mt-10 flex w-full flex-col items-start justify-between gap-3 rounded-card border border-line bg-subtle px-5 py-4 text-left transition-colors hover:border-line-strong sm:flex-row sm:items-center cursor-pointer"
        @click="openGlobalSearch"
      >
        <div class="flex items-center gap-3 text-[13.5px] text-ink-secondary">
          <Search :size="16" class="shrink-0 text-accent-text" />
          <span>
            任意页面按下
            <kbd class="rounded border border-line bg-elevated px-1.5 py-0.5 font-mono text-[11px] text-ink-primary">Ctrl K</kbd>
            或
            <kbd class="rounded border border-line bg-elevated px-1.5 py-0.5 font-mono text-[11px] text-ink-primary">⌘ K</kbd>
            即可唤起 Meilisearch 全文检索弹窗
          </span>
        </div>
        <span class="inline-flex shrink-0 items-center gap-1 text-[13px] font-medium text-accent-text">
          立即搜索
          <ArrowRight :size="14" />
        </span>
      </button>
    </section>

    <!-- 平台核心特性 -->
    <section class="border-t border-line-subtle bg-subtle/40">
      <div class="mx-auto max-w-[1280px] px-4 py-12 sm:px-6">
        <div class="grid gap-4 md:grid-cols-3">
          <div
            v-for="item in pillars"
            :key="item.title"
            class="rounded-card border border-line bg-elevated/80 p-5 transition-colors hover:border-line-strong"
          >
            <div class="mb-3 inline-flex h-9 w-9 items-center justify-center rounded-control bg-accent-soft text-accent-text">
              <component :is="item.icon" :size="18" :stroke-width="1.85" />
            </div>
            <h3 class="text-[14.5px] font-semibold text-ink-primary">{{ item.title }}</h3>
            <p class="mt-1.5 text-[13.5px] leading-[1.65] text-ink-muted">{{ item.desc }}</p>
          </div>
        </div>
      </div>
    </section>
  </PlazaLayout>
</template>
