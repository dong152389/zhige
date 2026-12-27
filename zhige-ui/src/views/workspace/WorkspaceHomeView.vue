<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  NAlert,
  NButton,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NRadio,
  NRadioGroup,
  NSelect,
  NSwitch,
  NTag,
  useDialog,
  type FormInst,
  type FormItemRule,
  type FormRules,
} from 'naive-ui'
import {
  ArrowRight,
  BookOpen,
  Eye,
  FileText,
  Globe,
  Heart,
  Lock,
  LockKeyhole,
  Plus,
  RefreshCw,
  Search,
  Star,
  Trash2,
} from 'lucide-vue-next'
import WorkspaceLayout from '@/layouts/WorkspaceLayout.vue'
import { ApiError } from '@/api/http'
import { createBook, deleteBook, listMyBooks } from '@/api/kb'
import { useAuthStore } from '@/stores/auth'
import {
  BOOK_CATEGORY_LABELS,
  BOOK_CATEGORY_OPTIONS,
  BOOK_VISIBILITY_META,
  BOOK_VISIBILITY_ORDER,
  type BookCategory,
  type BookVisibility,
  type KbBook,
} from '@/types/kb'
import { toastError, toastSuccess } from '@/utils/feedback'
import {
  BOOK_SLUG_REGEX,
  formatCompactCount,
  formatRelativeTime,
  isSafeMediaUrl,
} from '@/utils/kb'

type VisibilityFilter = 'ALL' | BookVisibility

const router = useRouter()
const authStore = useAuthStore()
const dialog = useDialog()

const loading = ref(false)
const loadError = ref('')
const books = ref<KbBook[]>([])
const failedCoverIds = ref<Set<string>>(new Set())

const visibilityFilter = ref<VisibilityFilter>('ALL')
const searchKeyword = ref('')
const deletingBookId = ref<string | null>(null)

// ============ 新建知识库弹窗 ============
const createModalOpen = ref(false)
const createFormRef = ref<FormInst | null>(null)
const creating = ref(false)
const createError = ref('')

const createForm = reactive<{
  name: string
  slug: string
  category: BookCategory
  description: string
  visibility: BookVisibility
  showInPlaza: boolean
  accessPassword: string
}>({
  name: '',
  slug: '',
  category: 'TECH',
  description: '',
  visibility: 'PRIVATE',
  showInPlaza: false,
  accessPassword: '',
})

const visibilityTabs = computed<Array<{ value: VisibilityFilter; label: string; count: number }>>(
  () => {
    const counts: Record<BookVisibility, number> = {
      PUBLIC: 0,
      PASSWORD: 0,
      PRIVATE: 0,
    }
    for (const book of books.value) {
      counts[book.visibility] += 1
    }
    return [
      { value: 'ALL', label: '全部', count: books.value.length },
      { value: 'PUBLIC', label: '公开', count: counts.PUBLIC },
      { value: 'PASSWORD', label: '加密', count: counts.PASSWORD },
      { value: 'PRIVATE', label: '私有', count: counts.PRIVATE },
    ]
  },
)

const filteredBooks = computed<KbBook[]>(() => {
  const kw = searchKeyword.value.trim().toLowerCase()
  return books.value.filter((book) => {
    if (visibilityFilter.value !== 'ALL' && book.visibility !== visibilityFilter.value) {
      return false
    }
    if (!kw) return true
    const catLabel = (BOOK_CATEGORY_LABELS[book.category] ?? '').toLowerCase()
    return (
      book.name.toLowerCase().includes(kw) ||
      book.slug.toLowerCase().includes(kw) ||
      (book.description || '').toLowerCase().includes(kw) ||
      catLabel.includes(kw)
    )
  })
})

const hasActiveFilter = computed(
  () => visibilityFilter.value !== 'ALL' || searchKeyword.value.trim().length > 0,
)

const previewSlugPath = computed(() => {
  const username = authStore.user?.username || 'username'
  const slug = createForm.slug.trim() || 'your-book-slug'
  return `/@${username}/${slug}`
})

const createRules: FormRules = {
  name: [
    {
      required: true,
      message: '请输入知识库名称',
      trigger: ['blur', 'input'],
      transform: (v: string) => v.trim(),
    },
    {
      max: 100,
      message: '知识库名称最多 100 个字符',
      trigger: ['blur', 'input'],
    },
  ],
  slug: [
    {
      required: true,
      message: '请输入访问路径标识（slug）',
      trigger: ['blur', 'input'],
      transform: (v: string) => v.trim(),
    },
    {
      validator: (_rule: FormItemRule, value: string) => {
        const trimmed = value?.trim() ?? ''
        if (!trimmed || BOOK_SLUG_REGEX.test(trimmed)) return true
        return new Error('仅支持 2–64 位字母、数字、下划线或连字符')
      },
      trigger: ['blur', 'input'],
    },
  ],
  description: [
    {
      max: 500,
      message: '简介最多 500 个字符',
      trigger: ['blur', 'input'],
    },
  ],
  accessPassword: [
    {
      validator: (_rule: FormItemRule, value: string) => {
        if (createForm.visibility !== 'PASSWORD') return true
        const trimmed = value?.trim() ?? ''
        if (!trimmed) return new Error('加密知识库请设置访问密码')
        if (trimmed.length < 4 || trimmed.length > 64) {
          return new Error('访问密码长度需在 4–64 位之间')
        }
        return true
      },
      trigger: ['blur', 'input'],
    },
  ],
}

function getSafeBookCover(book: KbBook): string {
  if (failedCoverIds.value.has(book.id)) return ''
  return isSafeMediaUrl(book.coverUrl) ? book.coverUrl.trim() : ''
}

function markCoverFailed(bookId: string): void {
  const next = new Set(failedCoverIds.value)
  next.add(bookId)
  failedCoverIds.value = next
}

async function fetchBooks(): Promise<void> {
  loading.value = true
  loadError.value = ''
  try {
    books.value = await listMyBooks()
  } catch (error: unknown) {
    loadError.value = error instanceof ApiError ? error.message : '加载知识库列表失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

function resetCreateForm(): void {
  createForm.name = ''
  createForm.slug = ''
  createForm.category = 'TECH'
  createForm.description = ''
  createForm.visibility = 'PRIVATE'
  createForm.showInPlaza = false
  createForm.accessPassword = ''
  createError.value = ''
}

function openCreateModal(): void {
  resetCreateForm()
  createModalOpen.value = true
}

function handleVisibilityChange(next: BookVisibility): void {
  if (next !== 'PUBLIC') {
    createForm.showInPlaza = false
  }
  if (next !== 'PASSWORD') {
    createForm.accessPassword = ''
  }
}

async function handleCreateSubmit(): Promise<void> {
  createError.value = ''
  try {
    await createFormRef.value?.validate()
  } catch {
    return
  }

  creating.value = true
  try {
    const created = await createBook({
      name: createForm.name.trim(),
      slug: createForm.slug.trim(),
      category: createForm.category,
      description: createForm.description.trim() || undefined,
      visibility: createForm.visibility,
      showInPlaza: createForm.visibility === 'PUBLIC' ? createForm.showInPlaza : false,
      accessPassword:
        createForm.visibility === 'PASSWORD' ? createForm.accessPassword.trim() : undefined,
    })
    createModalOpen.value = false
    toastSuccess(`知识库「${created.name}」已创建`)
    await router.push(`/workspace/books/${created.id}`)
  } catch (error: unknown) {
    createError.value = error instanceof ApiError ? error.message : '创建失败，请检查填写内容后重试'
  } finally {
    creating.value = false
  }
}

function clearFilters(): void {
  visibilityFilter.value = 'ALL'
  searchKeyword.value = ''
}

function confirmDeleteBook(book: KbBook): void {
  dialog.warning({
    title: `将「${book.name}」移入回收站？`,
    content: '知识库及其下属目录文档将一并移入回收站，可在 30 天内恢复；期间外部读者无法访问。',
    positiveText: '移入回收站',
    negativeText: '取消',
    onPositiveClick: async () => {
      deletingBookId.value = book.id
      try {
        await deleteBook(book.id)
        books.value = books.value.filter((item) => item.id !== book.id)
        toastSuccess(`已将「${book.name}」移入回收站`)
      } catch (error: unknown) {
        toastError(error instanceof ApiError ? error.message : '删除失败，请稍后重试')
      } finally {
        deletingBookId.value = null
      }
    },
  })
}

onMounted(() => {
  void fetchBooks()
})
</script>

<template>
  <WorkspaceLayout title="我的知识库" subtitle="创建并管理你的知识库、目录结构与访问权限">
    <template #header-actions>
      <NButton type="primary" size="small" @click="openCreateModal">
        <template #icon><Plus :size="15" /></template>
        新建知识库
      </NButton>
    </template>

    <!-- 筛选工具栏 -->
    <div class="mb-5 flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
      <div
        class="inline-flex flex-wrap items-center gap-1 rounded-control border border-line bg-subtle p-1"
        role="tablist"
        aria-label="按可见性筛选"
      >
        <button
          v-for="tab in visibilityTabs"
          :key="tab.value"
          type="button"
          role="tab"
          :aria-selected="visibilityFilter === tab.value"
          class="inline-flex h-[28px] items-center gap-1.5 rounded-[6px] px-2.5 text-[12.5px] font-medium transition-colors cursor-pointer"
          :class="
            visibilityFilter === tab.value
              ? 'bg-elevated text-ink-primary shadow-soft border border-line-subtle'
              : 'text-ink-muted hover:text-ink-primary border border-transparent'
          "
          @click="visibilityFilter = tab.value"
        >
          <span>{{ tab.label }}</span>
          <span
            class="rounded-full px-1.5 font-mono text-[10.5px] leading-[16px]"
            :class="
              visibilityFilter === tab.value
                ? 'bg-accent-soft text-accent-text'
                : 'bg-muted text-ink-faint'
            "
          >
            {{ tab.count }}
          </span>
        </button>
      </div>

      <div class="flex items-center gap-2">
        <NInput
          v-model:value="searchKeyword"
          placeholder="搜索名称、路径或分类…"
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
          aria-label="刷新列表"
          @click="fetchBooks"
        >
          <template #icon><RefreshCw :size="13.5" /></template>
        </NButton>
      </div>
    </div>

    <!-- 错误提示 -->
    <NAlert
      v-if="loadError"
      type="error"
      :show-icon="true"
      class="mb-5"
    >
      <div class="flex flex-wrap items-center justify-between gap-2">
        <span>{{ loadError }}</span>
        <NButton size="tiny" secondary @click="fetchBooks">重试</NButton>
      </div>
    </NAlert>

    <!-- 加载骨架 -->
    <div v-if="loading && books.length === 0" class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
      <div
        v-for="idx in 6"
        :key="idx"
        class="h-[208px] animate-pulse rounded-card border border-line bg-subtle p-5"
      />
    </div>

    <!-- 空态：尚未创建知识库 -->
    <div
      v-else-if="!loading && !loadError && books.length === 0"
      class="flex flex-col items-center justify-center rounded-card border border-dashed border-line-strong bg-subtle px-6 py-20 text-center"
    >
      <span class="inline-flex h-12 w-12 items-center justify-center rounded-card bg-accent-soft text-accent-text">
        <BookOpen :size="22" :stroke-width="1.8" />
      </span>
      <h2 class="mt-4 text-[16px] font-semibold tracking-tight text-ink-primary">
        还没有创建知识库
      </h2>
      <p class="mt-1.5 max-w-[390px] text-[13.5px] leading-[1.6] text-ink-muted">
        创建你的第一个知识库，使用 4 级灵活目录树组织技术笔记、团队手册或公开文档站。
      </p>
      <NButton type="primary" class="mt-5" @click="openCreateModal">
        <template #icon><Plus :size="15" /></template>
        新建第一个知识库
      </NButton>
    </div>

    <!-- 空态：筛选无结果 -->
    <div
      v-else-if="filteredBooks.length === 0"
      class="flex flex-col items-center justify-center rounded-card border border-dashed border-line-strong bg-subtle px-6 py-16 text-center"
    >
      <Search :size="20" class="text-ink-faint" />
      <h2 class="mt-3 text-[15px] font-semibold text-ink-primary">没有匹配的知识库</h2>
      <p class="mt-1 text-[13px] text-ink-muted">尝试调整关键词或切换可见性筛选条件。</p>
      <NButton v-if="hasActiveFilter" size="small" secondary class="mt-4" @click="clearFilters">
        清除筛选
      </NButton>
    </div>

    <!-- 知识库卡片网格 -->
    <div v-else class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
      <article
        v-for="book in filteredBooks"
        :key="book.id"
        class="group flex flex-col overflow-hidden rounded-card border border-line bg-elevated shadow-soft transition-all hover:border-accent-border hover:shadow-card"
      >
        <!-- 可选封面条 -->
        <div v-if="getSafeBookCover(book)" class="h-24 w-full overflow-hidden border-b border-line-subtle bg-subtle">
          <img
            :src="getSafeBookCover(book)"
            :alt="book.name"
            class="h-full w-full object-cover transition-transform duration-300 group-hover:scale-[1.02]"
            @error="markCoverFailed(book.id)"
          />
        </div>

        <div class="flex flex-1 flex-col p-5">
          <!-- 顶部图标与状态徽章 -->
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
                v-if="book.visibility === 'PUBLIC' && book.showInPlaza"
                size="small"
                :bordered="false"
                type="info"
              >
                广场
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

          <!-- 标题与路径 -->
          <RouterLink
            :to="`/workspace/books/${book.id}`"
            class="mt-3.5 block truncate text-[15.5px] font-semibold tracking-tight text-ink-primary transition-colors hover:text-accent-text"
          >
            {{ book.name }}
          </RouterLink>
          <p class="mt-0.5 truncate font-mono text-[11.5px] text-ink-faint">
            /@{{ book.ownerUsername }}/{{ book.slug }}
          </p>

          <!-- 简介 -->
          <p class="mt-2.5 line-clamp-2 min-h-[38px] text-[13px] leading-[1.55] text-ink-secondary">
            {{ book.description || '暂无简介' }}
          </p>

          <!-- 统计指标 -->
          <div class="mt-4 flex flex-wrap items-center justify-between gap-2 text-[12px] text-ink-muted">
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
                <Star :size="12.5" class="text-ink-faint" />
                {{ formatCompactCount(book.starCount) }}
              </span>
            </div>
            <span class="text-[11.5px] text-ink-faint">
              {{ formatRelativeTime(book.updatedAt) }}
            </span>
          </div>

          <!-- 底部操作栏 -->
          <div class="mt-4 flex items-center justify-between border-t border-line-subtle pt-3">
            <div class="flex items-center gap-3 text-[12.5px] font-medium">
              <RouterLink
                :to="`/workspace/books/${book.id}`"
                class="inline-flex items-center gap-1 text-accent-text transition-colors hover:text-accent-hover"
              >
                管理目录
                <ArrowRight :size="13" />
              </RouterLink>
              <RouterLink
                :to="`/@${book.ownerUsername}/${book.slug}`"
                class="inline-flex items-center gap-1 text-ink-secondary transition-colors hover:text-ink-primary"
              >
                <Eye :size="13" />
                预览阅读
              </RouterLink>
            </div>

            <button
              type="button"
              :disabled="deletingBookId === book.id"
              class="inline-flex h-7 w-7 items-center justify-center rounded-control text-ink-faint transition-colors hover:bg-[var(--zg-status-err-bg)] hover:text-[var(--zg-status-err)] disabled:opacity-50 cursor-pointer"
              title="删除到回收站"
              aria-label="删除到回收站"
              @click="confirmDeleteBook(book)"
            >
              <Trash2 :size="13.5" />
            </button>
          </div>
        </div>
      </article>
    </div>

    <!-- 新建知识库弹窗 -->
    <NModal
      v-model:show="createModalOpen"
      preset="card"
      title="新建知识库"
      :bordered="false"
      class="w-full max-w-[540px]"
      :mask-closable="!creating"
      :closable="!creating"
    >
      <NAlert
        v-if="createError"
        type="error"
        :show-icon="true"
        closable
        class="mb-4"
        @close="createError = ''"
      >
        {{ createError }}
      </NAlert>

      <NForm
        ref="createFormRef"
        :model="createForm"
        :rules="createRules"
        :show-require-mark="false"
        label-placement="top"
        @submit.prevent="handleCreateSubmit"
      >
        <NFormItem path="name" label="知识库名称">
          <NInput
            v-model:value="createForm.name"
            placeholder="例如：Spring Boot 实战手记"
            maxlength="100"
            show-count
            :disabled="creating"
          />
        </NFormItem>

        <div class="grid gap-x-4 sm:grid-cols-2">
          <NFormItem path="slug" label="访问路径标识（Slug）">
            <div class="w-full">
              <NInput
                v-model:value="createForm.slug"
                placeholder="例如：spring-boot-notes"
                maxlength="64"
                :disabled="creating"
              />
              <p class="mt-1 truncate font-mono text-[11px] text-ink-faint">
                {{ previewSlugPath }}
              </p>
            </div>
          </NFormItem>

          <NFormItem path="category" label="内容分类">
            <NSelect
              v-model:value="createForm.category"
              :options="BOOK_CATEGORY_OPTIONS"
              :disabled="creating"
            />
          </NFormItem>
        </div>

        <NFormItem path="description" label="简介">
          <NInput
            v-model:value="createForm.description"
            type="textarea"
            placeholder="简短介绍这个知识库收录的内容与目标读者（可选）"
            :autosize="{ minRows: 2, maxRows: 4 }"
            maxlength="500"
            show-count
            :disabled="creating"
          />
        </NFormItem>

        <NFormItem path="visibility" label="可见范围">
          <NRadioGroup
            v-model:value="createForm.visibility"
            :disabled="creating"
            class="w-full"
            @update:value="handleVisibilityChange"
          >
            <div class="grid gap-2 sm:grid-cols-3">
              <label
                v-for="vis in BOOK_VISIBILITY_ORDER"
                :key="vis"
                class="flex cursor-pointer flex-col gap-1 rounded-control border p-2.5 transition-colors"
                :class="
                  createForm.visibility === vis
                    ? 'border-[var(--zg-accent)] bg-accent-soft'
                    : 'border-line bg-subtle hover:border-line-strong'
                "
              >
                <NRadio :value="vis">
                  <span class="text-[13px] font-medium text-ink-primary">
                    {{ BOOK_VISIBILITY_META[vis].label }}
                  </span>
                </NRadio>
                <span class="pl-6 text-[11px] leading-[1.4] text-ink-muted">
                  {{ BOOK_VISIBILITY_META[vis].description }}
                </span>
              </label>
            </div>
          </NRadioGroup>
        </NFormItem>

        <!-- 仅公开可见时展示广场开关 -->
        <div
          v-if="createForm.visibility === 'PUBLIC'"
          class="mb-4 flex items-center justify-between gap-4 rounded-control border border-line bg-subtle px-3.5 py-3"
        >
          <div>
            <div class="text-[13px] font-medium text-ink-primary">同步展示到发现广场</div>
            <div class="mt-0.5 text-[11.5px] text-ink-muted">
              开启后其他用户可通过发现广场浏览并检索已发布文档。
            </div>
          </div>
          <NSwitch v-model:value="createForm.showInPlaza" :disabled="creating" />
        </div>

        <!-- 仅加密可见时展示访问密码 -->
        <NFormItem
          v-if="createForm.visibility === 'PASSWORD'"
          path="accessPassword"
          label="访客访问密码"
        >
          <NInput
            v-model:value="createForm.accessPassword"
            type="password"
            show-password-on="click"
            placeholder="设置 4–64 位访问密码"
            :disabled="creating"
            :input-props="{ autocomplete: 'new-password' }"
          />
        </NFormItem>

        <div class="flex items-center justify-end gap-2 pt-2">
          <NButton secondary :disabled="creating" @click="createModalOpen = false">
            取消
          </NButton>
          <NButton type="primary" attr-type="submit" :loading="creating">
            创建并进入管理
          </NButton>
        </div>
      </NForm>
    </NModal>
  </WorkspaceLayout>
</template>
