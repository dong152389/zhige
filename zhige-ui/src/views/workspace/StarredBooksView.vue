<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { NAlert, NButton, NInput, NTag } from 'naive-ui'
import {
  BookOpen,
  FileText,
  Globe,
  Heart,
  Lock,
  LockKeyhole,
  RefreshCw,
  Search,
  Star,
  StarOff,
} from 'lucide-vue-next'
import WorkspaceLayout from '@/layouts/WorkspaceLayout.vue'
import { ApiError } from '@/api/http'
import { listStarredBooks, toggleStarBook } from '@/api/kb'
import {
  BOOK_CATEGORY_LABELS,
  BOOK_VISIBILITY_META,
  type KbBook,
} from '@/types/kb'
import { toastError, toastSuccess } from '@/utils/feedback'
import { getAvatarInitial } from '@/utils/format'
import { formatCompactCount, formatRelativeTime, isSafeMediaUrl } from '@/utils/kb'

const loading = ref(false)
const loadError = ref('')
const books = ref<KbBook[]>([])
const searchKeyword = ref('')
const unstarringId = ref<string | null>(null)
const failedCoverIds = ref<Set<string>>(new Set())

const filteredBooks = computed<KbBook[]>(() => {
  const kw = searchKeyword.value.trim().toLowerCase()
  if (!kw) return books.value
  return books.value.filter((book) => {
    const categoryLabel = (BOOK_CATEGORY_LABELS[book.category] ?? '').toLowerCase()
    return (
      book.name.toLowerCase().includes(kw) ||
      book.slug.toLowerCase().includes(kw) ||
      book.ownerUsername.toLowerCase().includes(kw) ||
      (book.ownerNickname || '').toLowerCase().includes(kw) ||
      (book.description || '').toLowerCase().includes(kw) ||
      categoryLabel.includes(kw)
    )
  })
})

function getSafeBookCover(book: KbBook): string {
  if (failedCoverIds.value.has(book.id)) return ''
  return isSafeMediaUrl(book.coverUrl) ? book.coverUrl.trim() : ''
}

function markCoverFailed(bookId: string): void {
  const next = new Set(failedCoverIds.value)
  next.add(bookId)
  failedCoverIds.value = next
}

async function fetchStarred(): Promise<void> {
  loading.value = true
  loadError.value = ''
  try {
    books.value = await listStarredBooks()
  } catch (error: unknown) {
    loadError.value = error instanceof ApiError ? error.message : '加载收藏列表失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

async function handleUnstar(book: KbBook): Promise<void> {
  if (unstarringId.value) return
  unstarringId.value = book.id
  try {
    const status = await toggleStarBook(book.id)
    if (!status.starred) {
      books.value = books.value.filter((item) => item.id !== book.id)
      toastSuccess(`已取消收藏「${book.name}」`)
    } else {
      const target = books.value.find((item) => item.id === book.id)
      if (target) {
        target.starred = status.starred
        target.starCount = status.starCount
        target.likeCount = status.likeCount
        target.liked = status.liked
      }
    }
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '操作失败，请稍后重试')
  } finally {
    unstarringId.value = null
  }
}

onMounted(() => {
  void fetchStarred()
})
</script>

<template>
  <WorkspaceLayout title="我的收藏" subtitle="集中管理你收藏的优质知识库与作者站点">
    <div class="mb-5 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
      <div class="flex items-center gap-2 text-[13px] text-ink-muted">
        <span>共收藏</span>
        <span class="rounded-full bg-accent-soft px-2 py-0.5 font-mono text-[12px] font-medium text-accent-text">
          {{ books.length }}
        </span>
        <span>个知识库</span>
      </div>

      <div class="flex items-center gap-2">
        <NInput
          v-model:value="searchKeyword"
          placeholder="搜索名称、作者或分类…"
          clearable
          size="small"
          class="sm:w-[230px]"
        >
          <template #prefix>
            <Search :size="13.5" class="text-ink-faint" />
          </template>
        </NInput>

        <NButton
          size="small"
          secondary
          :loading="loading"
          aria-label="刷新收藏"
          @click="fetchStarred"
        >
          <template #icon><RefreshCw :size="13.5" /></template>
        </NButton>
      </div>
    </div>

    <NAlert v-if="loadError" type="error" :show-icon="true" class="mb-5">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <span>{{ loadError }}</span>
        <NButton size="tiny" secondary @click="fetchStarred">重试</NButton>
      </div>
    </NAlert>

    <!-- 加载骨架 -->
    <div v-if="loading && books.length === 0" class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
      <div
        v-for="idx in 3"
        :key="idx"
        class="h-[214px] animate-pulse rounded-card border border-line bg-subtle p-5"
      />
    </div>

    <!-- 空态 -->
    <div
      v-else-if="!loading && !loadError && books.length === 0"
      class="flex flex-col items-center justify-center rounded-card border border-dashed border-line-strong bg-subtle px-6 py-20 text-center"
    >
      <span class="inline-flex h-12 w-12 items-center justify-center rounded-card bg-accent-soft text-accent-text">
        <Star :size="22" :stroke-width="1.8" />
      </span>
      <h2 class="mt-4 text-[16px] font-semibold text-ink-primary">暂无收藏的知识库</h2>
      <p class="mt-1.5 max-w-[380px] text-[13.5px] leading-[1.6] text-ink-muted">
        在发现广场或阅读页点击「收藏」后，你关注的知识库都会汇总在此处方便随时查阅。
      </p>
      <RouterLink
        to="/"
        class="mt-5 inline-flex h-9 items-center rounded-control bg-accent px-4 text-[13px] font-medium text-[var(--zg-text-on-accent)] transition-colors hover:bg-accent-hover"
      >
        前往发现广场
      </RouterLink>
    </div>

    <!-- 筛选无结果 -->
    <div
      v-else-if="filteredBooks.length === 0"
      class="flex flex-col items-center justify-center rounded-card border border-dashed border-line-strong bg-subtle px-6 py-16 text-center"
    >
      <Search :size="20" class="text-ink-faint" />
      <h2 class="mt-3 text-[15px] font-semibold text-ink-primary">没有找到匹配的收藏</h2>
      <p class="mt-1 text-[13px] text-ink-muted">尝试更换搜索关键词。</p>
      <NButton size="small" secondary class="mt-4" @click="searchKeyword = ''">
        清除搜索
      </NButton>
    </div>

    <!-- 收藏卡片网格 -->
    <div v-else class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
      <article
        v-for="book in filteredBooks"
        :key="book.id"
        class="group flex flex-col overflow-hidden rounded-card border border-line bg-elevated shadow-soft transition-all hover:border-accent-border hover:shadow-card"
      >
        <div
          v-if="getSafeBookCover(book)"
          class="h-24 w-full overflow-hidden border-b border-line-subtle bg-subtle"
        >
          <img
            :src="getSafeBookCover(book)"
            :alt="book.name"
            class="h-full w-full object-cover transition-transform duration-300 group-hover:scale-[1.02]"
            @error="markCoverFailed(book.id)"
          />
        </div>

        <div class="flex flex-1 flex-col p-5">
          <!-- 顶部图标与状态 -->
          <div class="flex items-center justify-between gap-2">
            <span
              class="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-control"
              :class="
                book.visibility === 'PUBLIC'
                  ? 'bg-accent-soft text-accent-text'
                  : book.visibility === 'PASSWORD'
                    ? 'bg-[var(--zg-status-warn-bg)] text-[var(--zg-status-warn)]'
                    : 'bg-muted text-ink-secondary'
              "
            >
              <Globe v-if="book.visibility === 'PUBLIC'" :size="15" :stroke-width="1.85" />
              <Lock v-else-if="book.visibility === 'PASSWORD'" :size="15" :stroke-width="1.85" />
              <LockKeyhole v-else :size="15" :stroke-width="1.85" />
            </span>

            <div class="flex flex-wrap items-center justify-end gap-1.5">
              <NTag
                v-if="book.auditStatus === 'TAKEDOWN'"
                size="small"
                type="error"
                :bordered="false"
              >
                已下架
              </NTag>
              <NTag
                :type="BOOK_VISIBILITY_META[book.visibility].tagType"
                size="small"
                :bordered="false"
              >
                {{ BOOK_VISIBILITY_META[book.visibility].label }}
              </NTag>
              <span class="rounded-full bg-muted px-2 py-0.5 text-[11px] font-medium text-ink-secondary">
                {{ BOOK_CATEGORY_LABELS[book.category] || '其他' }}
              </span>
            </div>
          </div>

          <!-- 标题 -->
          <RouterLink
            :to="`/@${book.ownerUsername}/${book.slug}`"
            class="mt-3.5 block truncate text-[15.5px] font-semibold tracking-tight text-ink-primary transition-colors hover:text-accent-text"
          >
            {{ book.name }}
          </RouterLink>

          <!-- 作者链接 -->
          <RouterLink
            :to="`/@${book.ownerUsername}`"
            class="mt-1.5 inline-flex w-fit items-center gap-1.5 text-[12px] text-ink-muted transition-colors hover:text-ink-primary"
          >
            <span
              class="inline-flex h-[18px] w-[18px] shrink-0 items-center justify-center rounded-full border border-accent-border bg-accent-soft text-[10px] font-semibold text-accent-text"
            >
              {{ getAvatarInitial(book.ownerNickname || book.ownerUsername) }}
            </span>
            <span class="truncate">{{ book.ownerNickname || book.ownerUsername }}</span>
            <span class="font-mono text-[11px] text-ink-faint">@{{ book.ownerUsername }}</span>
          </RouterLink>

          <!-- 简介 -->
          <p class="mt-2.5 line-clamp-2 min-h-[38px] text-[13px] leading-[1.55] text-ink-secondary">
            {{ book.description || '暂无简介' }}
          </p>

          <!-- 指标 -->
          <div class="mt-4 flex items-center justify-between gap-2 text-[12px] text-ink-muted">
            <div class="flex items-center gap-3">
              <span class="inline-flex items-center gap-1" title="文档数">
                <FileText :size="12.5" class="text-ink-faint" />
                {{ formatCompactCount(book.docCount) }}
              </span>
              <span class="inline-flex items-center gap-1" title="点赞数">
                <Heart :size="12.5" class="text-ink-faint" />
                {{ formatCompactCount(book.likeCount) }}
              </span>
              <span class="inline-flex items-center gap-1" title="收藏数">
                <Star :size="12.5" class="text-[var(--zg-status-warn)]" />
                {{ formatCompactCount(book.starCount) }}
              </span>
            </div>
            <span class="text-[11.5px] text-ink-faint">
              {{ formatRelativeTime(book.updatedAt) }}
            </span>
          </div>

          <!-- 底部操作栏 -->
          <div class="mt-4 flex items-center justify-between border-t border-line-subtle pt-3">
            <RouterLink
              :to="`/@${book.ownerUsername}/${book.slug}`"
              class="inline-flex items-center gap-1.5 text-[12.5px] font-medium text-accent-text transition-colors hover:text-accent-hover"
            >
              <BookOpen :size="13.5" />
              打开阅读
            </RouterLink>

            <NButton
              size="tiny"
              quaternary
              :loading="unstarringId === book.id"
              :disabled="unstarringId !== null && unstarringId !== book.id"
              @click="handleUnstar(book)"
            >
              <template #icon><StarOff :size="13" /></template>
              取消收藏
            </NButton>
          </div>
        </div>
      </article>
    </div>
  </WorkspaceLayout>
</template>
