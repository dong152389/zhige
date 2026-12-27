<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowLeft,
  BookOpen,
  BookX,
  ChevronRight,
  Clock,
  FilePenLine,
  FileQuestion,
  FileText,
  Heart,
  LogIn,
  RefreshCw,
  ShieldAlert,
  Star,
} from 'lucide-vue-next'
import ReaderLayout from '@/layouts/ReaderLayout.vue'
import ReaderPasswordGate from '@/components/reader/ReaderPasswordGate.vue'
import ReaderPrevNext from '@/components/reader/ReaderPrevNext.vue'
import ReaderSidebarTree from '@/components/reader/ReaderSidebarTree.vue'
import ReaderToc from '@/components/reader/ReaderToc.vue'
import MarkdownPreview from '@/components/editor/MarkdownPreview.vue'
import { ApiError } from '@/api/http'
import { toggleLikeBook, toggleStarBook } from '@/api/kb'
import { getPublicBook, getPublicDoc, verifyBookPassword } from '@/api/reader'
import { useAuthStore } from '@/stores/auth'
import { ErrorCode } from '@/types/api'
import type { TocItem } from '@/types/doc'
import {
  parseBookPasswordTeaser,
  type BookPasswordTeaser,
  type PublicBookMeta,
  type PublicDocDetail,
  type PublicDocTreeNode,
} from '@/types/reader'
import { readBookToken, removeBookToken, saveBookToken } from '@/utils/bookToken'
import { toastError, toastInfo } from '@/utils/feedback'
import { formatDateTime } from '@/utils/format'
import { formatCompactCount } from '@/utils/kb'

type BookViewState = 'loading' | 'ready' | 'password-required' | 'forbidden' | 'not-found' | 'error'
type DocErrorState = 'none' | 'not-found' | 'forbidden' | 'error'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const username = computed(() => String(route.params.username ?? '').trim())
const bookSlug = computed(() => String(route.params.bookSlug ?? '').trim())
const docSlug = computed(() => (route.params.docSlug ? String(route.params.docSlug).trim() : ''))

const viewState = ref<BookViewState>('loading')
const bookErrorMessage = ref('')
const book = ref<PublicBookMeta | null>(null)
const tree = ref<PublicDocTreeNode[]>([])
const firstDocSlug = ref<string | null>(null)
const loadedBookKey = ref('')

// 加密验证状态
const teaser = ref<BookPasswordTeaser | null>(null)
const verifyPending = ref(false)
const verifyError = ref('')

// 文档状态
const doc = ref<PublicDocDetail | null>(null)
const docLoading = ref(false)
const docErrorState = ref<DocErrorState>('none')
const docErrorMessage = ref('')
const emptyBook = ref(false)
const liveToc = ref<TocItem[]>([])
const articleWrapRef = ref<HTMLElement | null>(null)

// 互动状态
const likePending = ref(false)
const starPending = ref(false)

let bookRequestSeq = 0
let docRequestSeq = 0

const effectiveBookTitle = computed(
  () => book.value?.name || teaser.value?.name || bookSlug.value || '知识库',
)
const effectiveAuthorName = computed(
  () => book.value?.ownerNickname || teaser.value?.ownerNickname || username.value,
)
const effectiveToc = computed<TocItem[]>(() =>
  liveToc.value.length > 0 ? liveToc.value : (doc.value?.toc ?? []),
)
const editLink = computed(() => {
  if (!book.value?.isOwner) return ''
  if (doc.value && !docLoading.value && docErrorState.value === 'none') {
    return `/workspace/books/${encodeURIComponent(book.value.id)}/docs/${encodeURIComponent(doc.value.id)}/edit`
  }
  return `/workspace/books/${encodeURIComponent(book.value.id)}`
})

const hideSidebars = computed(() => viewState.value !== 'ready' && viewState.value !== 'loading')
const showSearch = computed(() => viewState.value === 'ready')

function buildTeaserFromBook(meta: PublicBookMeta): BookPasswordTeaser {
  return {
    bookId: meta.id,
    slug: meta.slug,
    name: meta.name,
    description: meta.description,
    coverUrl: meta.coverUrl,
    category: meta.category,
    ownerUsername: meta.ownerUsername,
    ownerNickname: meta.ownerNickname,
    ownerAvatarUrl: meta.ownerAvatarUrl,
  }
}

function updatePageTitle(): void {
  if (viewState.value === 'password-required') {
    document.title = `受保护的知识库 · ${teaser.value?.name || bookSlug.value} - 知阁`
  } else if (viewState.value === 'forbidden') {
    document.title = '无权限访问 - 知阁'
  } else if (viewState.value === 'not-found') {
    document.title = '知识库不存在 - 知阁'
  } else if (book.value && doc.value && !docLoading.value && docErrorState.value === 'none') {
    document.title = `${doc.value.title} · ${book.value.name} - 知阁`
  } else if (book.value) {
    document.title = `${book.value.name} - 知阁`
  } else {
    document.title = '知识库阅读 - 知阁'
  }
}

function enterPasswordGate(rawTeaserData: unknown): void {
  removeBookToken(username.value, bookSlug.value)
  const parsed = parseBookPasswordTeaser(rawTeaserData)
  teaser.value = parsed ?? (book.value ? buildTeaserFromBook(book.value) : null)
  verifyError.value = ''
  viewState.value = 'password-required'
  doc.value = null
  docLoading.value = false
  liveToc.value = []
  updatePageTitle()
}

function handleTocChange(toc: TocItem[]): void {
  liveToc.value = toc
}

function docPath(slug: string): string {
  return `/@${encodeURIComponent(username.value)}/${encodeURIComponent(bookSlug.value)}/${encodeURIComponent(slug)}`
}

async function scrollAfterDocLoad(): Promise<void> {
  await nextTick()
  const hash = route.hash ? decodeURIComponent(route.hash.slice(1)) : ''
  if (hash) {
    const el = document.getElementById(hash)
    if (el) {
      el.scrollIntoView({ behavior: 'auto', block: 'start' })
      return
    }
  }
  window.scrollTo({ top: 0, behavior: 'auto' })
}

async function loadDoc(targetDocSlug: string): Promise<void> {
  const currentUsername = username.value
  const currentBookSlug = bookSlug.value
  if (!currentUsername || !currentBookSlug || !targetDocSlug) return

  const seq = ++docRequestSeq
  emptyBook.value = false
  docLoading.value = true
  docErrorState.value = 'none'
  docErrorMessage.value = ''
  liveToc.value = []

  const token = readBookToken(currentUsername, currentBookSlug) ?? undefined

  try {
    const data = await getPublicDoc(currentUsername, currentBookSlug, targetDocSlug, token)
    if (seq !== docRequestSeq) return
    doc.value = data
    docLoading.value = false
    updatePageTitle()
    await scrollAfterDocLoad()
  } catch (error: unknown) {
    if (seq !== docRequestSeq) return
    doc.value = null
    docLoading.value = false

    if (error instanceof ApiError) {
      if (error.code === ErrorCode.BOOK_PASSWORD_REQUIRED) {
        enterPasswordGate(error.data)
        return
      }
      if (error.code === ErrorCode.NOT_FOUND || error.status === 404) {
        docErrorState.value = 'not-found'
        docErrorMessage.value = error.message || '该文档不存在、尚未发布或已被移入回收站。'
      } else if (error.code === ErrorCode.FORBIDDEN || error.status === 403) {
        docErrorState.value = 'forbidden'
        docErrorMessage.value = error.message || '您当前无权查看这篇文档。'
      } else {
        docErrorState.value = 'error'
        docErrorMessage.value = error.message || '加载文档内容失败，请稍后重试。'
      }
    } else {
      docErrorState.value = 'error'
      docErrorMessage.value = '网络异常，加载文档内容失败。'
    }
    updatePageTitle()
  }
}

async function handleMissingDocSlug(): Promise<void> {
  if (firstDocSlug.value) {
    docLoading.value = true
    await router.replace({
      name: 'reader-doc',
      params: {
        username: username.value,
        bookSlug: bookSlug.value,
        docSlug: firstDocSlug.value,
      },
      hash: route.hash,
    })
    return
  }
  docRequestSeq += 1
  doc.value = null
  docLoading.value = false
  docErrorState.value = 'none'
  liveToc.value = []
  emptyBook.value = true
  updatePageTitle()
}

async function loadBook(): Promise<void> {
  const currentUsername = username.value
  const currentBookSlug = bookSlug.value
  const currentDocSlug = docSlug.value
  const bookKey = `${currentUsername}/${currentBookSlug}`

  const seq = ++bookRequestSeq
  // 作废上一个尚未完成的文档请求，防止竞态覆盖新知识库视图
  docRequestSeq += 1

  viewState.value = 'loading'
  bookErrorMessage.value = ''
  verifyError.value = ''
  doc.value = null
  docLoading.value = false
  docErrorState.value = 'none'
  emptyBook.value = false
  liveToc.value = []

  if (!currentUsername || !currentBookSlug) {
    book.value = null
    tree.value = []
    firstDocSlug.value = null
    viewState.value = 'not-found'
    updatePageTitle()
    return
  }

  const token = readBookToken(currentUsername, currentBookSlug) ?? undefined

  try {
    const data = await getPublicBook(currentUsername, currentBookSlug, token)
    if (seq !== bookRequestSeq) return

    book.value = data.book
    tree.value = data.tree
    firstDocSlug.value = data.firstDocSlug
    loadedBookKey.value = bookKey
    teaser.value = null
    viewState.value = 'ready'
    updatePageTitle()

    if (!currentDocSlug) {
      await handleMissingDocSlug()
    } else {
      await loadDoc(currentDocSlug)
    }
  } catch (error: unknown) {
    if (seq !== bookRequestSeq) return
    book.value = null
    tree.value = []
    firstDocSlug.value = null
    loadedBookKey.value = ''

    if (error instanceof ApiError) {
      if (error.code === ErrorCode.BOOK_PASSWORD_REQUIRED) {
        enterPasswordGate(error.data)
        return
      }
      if (error.code === ErrorCode.FORBIDDEN || error.status === 403) {
        viewState.value = 'forbidden'
        bookErrorMessage.value = error.message || '该知识库为私有或受限制状态，当前账号无权限访问。'
        updatePageTitle()
        return
      }
      if (error.code === ErrorCode.NOT_FOUND || error.status === 404) {
        viewState.value = 'not-found'
        bookErrorMessage.value = error.message || '该知识库可能不存在、已改名或已被下架。'
        updatePageTitle()
        return
      }
      bookErrorMessage.value = error.message || '加载知识库失败，请稍后重试。'
    } else {
      bookErrorMessage.value = '网络异常，无法加载知识库信息。'
    }
    viewState.value = 'error'
    updatePageTitle()
  }
}

async function handleVerifyPassword(password: string): Promise<void> {
  if (verifyPending.value) return
  verifyPending.value = true
  verifyError.value = ''

  try {
    const result = await verifyBookPassword(username.value, bookSlug.value, password)
    saveBookToken(username.value, bookSlug.value, result.bookAccessToken)
    await loadBook()
  } catch (error: unknown) {
    if (error instanceof ApiError) {
      if (error.code === ErrorCode.RATE_LIMITED || error.status === 429) {
        verifyError.value = error.message || '密码尝试过于频繁，请稍后再试。'
      } else {
        verifyError.value = error.message || '访问密码不正确，请核对后重试。'
      }
    } else {
      verifyError.value = '网络异常，验证请求未完成，请稍后重试。'
    }
  } finally {
    verifyPending.value = false
  }
}

function redirectToLogin(): void {
  void router.push({
    name: 'login',
    query: { redirect: route.fullPath },
  })
}

async function handleToggleInteraction(kind: 'like' | 'star'): Promise<void> {
  if (!book.value) return
  if (!authStore.isAuthenticated) {
    toastInfo(kind === 'like' ? '请先登录后再点赞知识库' : '请先登录后再收藏知识库')
    redirectToLogin()
    return
  }

  const pendingRef = kind === 'like' ? likePending : starPending
  if (pendingRef.value) return
  pendingRef.value = true

  const token = readBookToken(username.value, bookSlug.value) ?? undefined

  try {
    const status =
      kind === 'like'
        ? await toggleLikeBook(book.value.id, token)
        : await toggleStarBook(book.value.id, token)
    if (book.value) {
      book.value = {
        ...book.value,
        liked: status.liked,
        starred: status.starred,
        likeCount: status.likeCount,
        starCount: status.starCount,
      }
    }
  } catch (error: unknown) {
    if (error instanceof ApiError) {
      if (error.code === ErrorCode.BOOK_PASSWORD_REQUIRED) {
        enterPasswordGate(error.data)
        return
      }
      if (error.code === ErrorCode.UNAUTHORIZED || error.status === 401) {
        toastInfo('登录已过期，请重新登录后操作')
        redirectToLogin()
        return
      }
      toastError(error.message || '操作失败，请稍后重试')
    } else {
      toastError('网络异常，操作失败，请稍后重试')
    }
  } finally {
    pendingRef.value = false
  }
}

// 知识库维度变化或登录用户切换时重新拉取完整知识库信息与目录树
watch(
  [username, bookSlug, () => authStore.user?.id ?? ''],
  () => {
    void loadBook()
  },
  { immediate: true },
)

// 同一知识库内切换文档时仅刷新正文，保持侧边栏目录树零闪烁
watch(docSlug, (nextSlug) => {
  const currentKey = `${username.value}/${bookSlug.value}`
  if (viewState.value !== 'ready' || loadedBookKey.value !== currentKey) return
  if (!nextSlug) {
    void handleMissingDocSlug()
    return
  }
  void loadDoc(nextSlug)
})

onBeforeUnmount(() => {
  bookRequestSeq += 1
  docRequestSeq += 1
})
</script>

<template>
  <ReaderLayout
    :book-title="effectiveBookTitle"
    :book-id="book?.id ?? ''"
    :book-slug="book?.slug || bookSlug"
    :author-username="book?.ownerUsername || teaser?.ownerUsername || username"
    :author-display-name="effectiveAuthorName"
    :category="book?.category"
    :visibility="book?.visibility"
    :doc-count="book?.docCount"
    :view-count="book?.viewCount"
    :cover-url="book?.coverUrl"
    :hide-sidebars="hideSidebars"
    :show-book-card="viewState === 'ready' && Boolean(book)"
    :show-search="showSearch"
  >
    <!-- 顶栏右侧互动与作者快捷编辑按钮 -->
    <template v-if="viewState === 'ready' && book" #topbar-actions>
      <button
        type="button"
        class="rd-action-pill"
        :class="{ 'is-liked': book.liked }"
        :disabled="likePending"
        :title="book.liked ? '取消点赞' : '点赞知识库'"
        @click="handleToggleInteraction('like')"
      >
        <Heart :size="14" :fill="book.liked ? 'currentColor' : 'none'" />
        <span class="rd-action-count">{{ formatCompactCount(book.likeCount) }}</span>
      </button>

      <button
        type="button"
        class="rd-action-pill"
        :class="{ 'is-starred': book.starred }"
        :disabled="starPending"
        :title="book.starred ? '取消收藏' : '收藏知识库'"
        @click="handleToggleInteraction('star')"
      >
        <Star :size="14" :fill="book.starred ? 'currentColor' : 'none'" />
        <span class="rd-action-count">{{ formatCompactCount(book.starCount) }}</span>
      </button>

      <RouterLink
        v-if="book.isOwner && editLink"
        :to="editLink"
        class="rd-edit-link"
        title="前往在线编辑器"
      >
        <FilePenLine :size="14" />
        <span class="rd-action-text">去编辑</span>
      </RouterLink>
    </template>

    <!-- 左侧多级可折叠目录树 -->
    <template #sidebar="{ closeSidebar }">
      <div v-if="viewState === 'loading'" class="rd-skel-sidebar" aria-hidden="true">
        <div class="rd-skel-card" />
        <div class="rd-skel-line w-60" />
        <div class="rd-skel-line w-85" />
        <div class="rd-skel-line w-75" />
        <div class="rd-skel-line w-90" />
        <div class="rd-skel-line w-55 mt-lg" />
        <div class="rd-skel-line w-80" />
        <div class="rd-skel-line w-70" />
      </div>

      <ReaderSidebarTree
        v-else-if="viewState === 'ready'"
        :nodes="tree"
        :username="username"
        :book-slug="bookSlug"
        :active-doc-slug="docSlug"
        @navigate="closeSidebar"
      />
    </template>

    <!-- 主视图 1：加密知识库密码门禁 -->
    <ReaderPasswordGate
      v-if="viewState === 'password-required'"
      :teaser="teaser"
      :username="username"
      :book-slug="bookSlug"
      :submitting="verifyPending"
      :error-message="verifyError"
      @submit="handleVerifyPassword"
      @clear-error="verifyError = ''"
    />

    <!-- 主视图 2：无权限访问 (40301) -->
    <section v-else-if="viewState === 'forbidden'" class="rd-status-stage">
      <div class="rd-status-card">
        <span class="rd-status-icon is-warn">
          <ShieldAlert :size="24" />
        </span>
        <p class="rd-status-code">403</p>
        <h1 class="rd-status-title">无权限访问此知识库</h1>
        <p class="rd-status-desc">{{ bookErrorMessage }}</p>
        <div class="rd-status-actions">
          <RouterLink to="/" class="rd-btn-secondary">
            <ArrowLeft :size="14" />
            返回发现广场
          </RouterLink>
          <button
            v-if="!authStore.isAuthenticated"
            type="button"
            class="rd-btn-primary"
            @click="redirectToLogin"
          >
            <LogIn :size="14" />
            登录账号
          </button>
        </div>
      </div>
    </section>

    <!-- 主视图 3：知识库不存在或已下架 (40401) -->
    <section v-else-if="viewState === 'not-found'" class="rd-status-stage">
      <div class="rd-status-card">
        <span class="rd-status-icon">
          <BookX :size="24" />
        </span>
        <p class="rd-status-code">404</p>
        <h1 class="rd-status-title">知识库不存在</h1>
        <p class="rd-status-desc">{{ bookErrorMessage || '未找到对应的知识库，它可能已被删除、改名或违规下架。' }}</p>
        <div class="rd-status-actions">
          <RouterLink to="/" class="rd-btn-primary">
            <ArrowLeft :size="14" />
            返回发现广场
          </RouterLink>
        </div>
      </div>
    </section>

    <!-- 主视图 4：网络 / 服务异常 -->
    <section v-else-if="viewState === 'error'" class="rd-status-stage">
      <div class="rd-status-card">
        <h1 class="rd-status-title">加载失败</h1>
        <p class="rd-status-desc">{{ bookErrorMessage }}</p>
        <div class="rd-status-actions">
          <RouterLink to="/" class="rd-btn-secondary">
            <ArrowLeft :size="14" />
            返回发现广场
          </RouterLink>
          <button type="button" class="rd-btn-primary" @click="loadBook">
            <RefreshCw :size="14" />
            重新加载
          </button>
        </div>
      </div>
    </section>

    <!-- 主视图 5：知识库加载中骨架 -->
    <div v-else-if="viewState === 'loading'" class="rd-skel-prose" aria-hidden="true">
      <div class="rd-skel-line w-35" />
      <div class="rd-skel-title w-70" />
      <div class="rd-skel-line w-45" />
      <div class="rd-skel-sep" />
      <div class="rd-skel-line w-100" />
      <div class="rd-skel-line w-92" />
      <div class="rd-skel-line w-85" />
      <div class="rd-skel-block" />
      <div class="rd-skel-line w-95" />
      <div class="rd-skel-line w-78" />
    </div>

    <!-- 主视图 6：知识库就绪 -->
    <template v-else-if="viewState === 'ready' && book">
      <!-- 空知识库（暂无任何已发布文档） -->
      <section v-if="emptyBook" class="rd-empty-book">
        <div class="rd-empty-icon">
          <BookOpen :size="24" :stroke-width="1.65" />
        </div>
        <h1 class="rd-empty-title">{{ book.name }}</h1>
        <p v-if="book.description" class="rd-empty-desc">{{ book.description }}</p>
        <p class="rd-empty-sub">该知识库尚未发布任何文档</p>
        <div class="rd-status-actions">
          <RouterLink
            v-if="book.isOwner"
            :to="`/workspace/books/${encodeURIComponent(book.id)}`"
            class="rd-btn-primary"
          >
            <FilePenLine :size="14" />
            前往工作台写作
          </RouterLink>
          <RouterLink to="/" class="rd-btn-secondary">
            <ArrowLeft :size="14" />
            返回发现广场
          </RouterLink>
        </div>
      </section>

      <!-- 切换文档加载骨架 -->
      <div v-else-if="docLoading" class="rd-skel-prose" aria-hidden="true">
        <div class="rd-skel-line w-35" />
        <div class="rd-skel-title w-65" />
        <div class="rd-skel-line w-45" />
        <div class="rd-skel-sep" />
        <div class="rd-skel-line w-100" />
        <div class="rd-skel-line w-88" />
        <div class="rd-skel-line w-95" />
        <div class="rd-skel-block" />
      </div>

      <!-- 单篇文档加载错误 -->
      <section v-else-if="docErrorState !== 'none'" class="rd-doc-error">
        <span class="rd-status-icon" :class="{ 'is-warn': docErrorState === 'forbidden' }">
          <ShieldAlert v-if="docErrorState === 'forbidden'" :size="22" />
          <FileQuestion v-else :size="22" />
        </span>
        <h1 class="rd-status-title">
          {{
            docErrorState === 'not-found'
              ? '文档不存在或尚未发布'
              : docErrorState === 'forbidden'
                ? '无权查看此文档'
                : '文档加载失败'
          }}
        </h1>
        <p class="rd-status-desc">{{ docErrorMessage }}</p>
        <div class="rd-status-actions">
          <button
            v-if="docErrorState === 'error'"
            type="button"
            class="rd-btn-primary"
            @click="loadDoc(docSlug)"
          >
            <RefreshCw :size="14" />
            重试
          </button>
          <RouterLink
            v-if="firstDocSlug && firstDocSlug !== docSlug"
            :to="docPath(firstDocSlug)"
            class="rd-btn-secondary"
          >
            <BookOpen :size="14" />
            阅读首篇文档
          </RouterLink>
        </div>
      </section>

      <!-- 正常文档正文（100% 复用 MarkdownPreview 统一渲染管线） -->
      <div v-else-if="doc" class="rd-doc-shell">
        <nav v-if="doc.breadcrumbs.length > 0" class="rd-breadcrumbs" aria-label="面包屑导航">
          <span class="rd-crumb-root">{{ book.name }}</span>
          <template v-for="(crumb, idx) in doc.breadcrumbs" :key="`${crumb.slug}-${idx}`">
            <ChevronRight :size="12" class="rd-crumb-sep" aria-hidden="true" />
            <RouterLink
              v-if="crumb.readable && idx < doc.breadcrumbs.length - 1"
              :to="docPath(crumb.slug)"
              class="rd-crumb-link"
            >
              {{ crumb.title }}
            </RouterLink>
            <span
              v-else
              class="rd-crumb-text"
              :class="{ 'is-current': idx === doc.breadcrumbs.length - 1 }"
            >
              {{ crumb.title }}
            </span>
          </template>
        </nav>

        <header class="rd-doc-header">
          <h1 class="rd-doc-title">{{ doc.title }}</h1>

          <div class="rd-doc-meta">
            <span v-if="doc.currentVersionNo > 0" class="rd-version-badge">
              v{{ doc.currentVersionNo }}
            </span>
            <span class="rd-meta-item">
              <FileText :size="13" />
              {{ formatCompactCount(doc.wordCount) }} 字
            </span>
            <span class="rd-meta-dot" aria-hidden="true">·</span>
            <span class="rd-meta-item">
              <Clock :size="13" />
              {{ doc.lastPublishedAt ? '发布于' : '更新于' }}
              {{ formatDateTime(doc.lastPublishedAt || doc.updatedAt) }}
            </span>
          </div>
        </header>

        <div :key="doc.id" ref="articleWrapRef" class="rd-article-wrap">
          <MarkdownPreview
            :markdown="doc.content"
            embedded
            empty-hint="作者尚未填写此文档的正文内容。"
            @toc-change="handleTocChange"
          />
        </div>
      </div>
    </template>

    <!-- 底部上下篇导航 -->
    <template #footer>
      <ReaderPrevNext
        v-if="viewState === 'ready' && doc && !docLoading && docErrorState === 'none'"
        :username="username"
        :book-slug="bookSlug"
        :prev-doc="doc.prevDoc"
        :next-doc="doc.nextDoc"
      />
    </template>

    <!-- 右侧滚动高亮大纲（TOC） -->
    <template #toc>
      <div v-if="viewState === 'loading' || docLoading" class="rd-skel-toc" aria-hidden="true">
        <div class="rd-skel-line w-45" />
        <div class="rd-skel-line w-80" />
        <div class="rd-skel-line w-70" />
        <div class="rd-skel-line w-85" />
        <div class="rd-skel-line w-60" />
      </div>

      <ReaderToc
        v-else-if="viewState === 'ready' && doc && docErrorState === 'none'"
        :items="effectiveToc"
        :container-el="articleWrapRef"
      />
    </template>
  </ReaderLayout>
</template>

<style scoped>
/* 顶栏互动按钮 */
.rd-action-pill,
.rd-edit-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 32px;
  padding: 0 10px;
  border-radius: var(--zg-radius-md);
  border: 1px solid var(--zg-border-default);
  background-color: transparent;
  color: var(--zg-text-secondary);
  font-size: 12.5px;
  font-weight: 540;
  text-decoration: none;
  cursor: pointer;
  transition: background-color 140ms var(--zg-ease), border-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.rd-action-pill:hover:not(:disabled),
.rd-edit-link:hover {
  background-color: var(--zg-bg-hover);
  border-color: var(--zg-border-strong);
  color: var(--zg-text-primary);
}

.rd-action-pill:disabled {
  opacity: 0.6;
  cursor: wait;
}

.rd-action-pill.is-liked {
  background-color: var(--zg-callout-danger-bg);
  border-color: var(--zg-callout-danger-border);
  color: var(--zg-callout-danger-title);
}

.rd-action-pill.is-starred {
  background-color: var(--zg-callout-warning-bg);
  border-color: var(--zg-callout-warning-border);
  color: var(--zg-callout-warning-title);
}

.rd-action-count {
  font-family: var(--zg-font-mono);
  font-size: 11.5px;
  line-height: 1;
}

/* 文档头部面包屑、标题与元信息 */
.rd-breadcrumbs {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px;
  margin-bottom: 14px;
  font-size: 12.5px;
  color: var(--zg-text-faint);
}

.rd-crumb-root {
  color: var(--zg-text-muted);
  font-weight: 520;
}

.rd-crumb-sep {
  color: var(--zg-text-faint);
  opacity: 0.7;
  flex-shrink: 0;
}

.rd-crumb-link {
  color: var(--zg-text-muted);
  text-decoration: none;
  transition: color 130ms var(--zg-ease);
}

.rd-crumb-link:hover {
  color: var(--zg-accent-text);
}

.rd-crumb-text {
  color: var(--zg-text-muted);
}

.rd-crumb-text.is-current {
  color: var(--zg-text-secondary);
  font-weight: 540;
}

.rd-doc-header {
  margin-bottom: 28px;
  padding-bottom: 20px;
  border-bottom: 1px solid var(--zg-border-subtle);
}

.rd-doc-title {
  margin: 0;
  font-size: clamp(1.85rem, 3vw, 2.2rem);
  font-weight: 720;
  line-height: 1.24;
  letter-spacing: -0.03em;
  color: var(--zg-text-primary);
  word-break: break-word;
}

.rd-doc-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-top: 14px;
  font-size: 12.5px;
  color: var(--zg-text-faint);
}

.rd-version-badge {
  display: inline-flex;
  align-items: center;
  padding: 1.5px 7.5px;
  border-radius: 999px;
  border: 1px solid var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-family: var(--zg-font-mono);
  font-size: 11px;
  font-weight: 600;
  line-height: 1.4;
}

.rd-meta-item {
  display: inline-flex;
  align-items: center;
  gap: 4.5px;
}

.rd-meta-dot {
  opacity: 0.6;
}

.rd-article-wrap {
  min-width: 0;
}

/* 居中状态页（403 / 404 / error） */
.rd-status-stage {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: calc(100vh - var(--zg-header-height));
  padding: 40px 20px 64px;
}

.rd-status-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  width: 100%;
  max-width: 460px;
  padding: 40px 28px;
  border-radius: var(--zg-radius-xl);
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-card);
  text-align: center;
}

.rd-status-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 52px;
  height: 52px;
  border-radius: var(--zg-radius-lg);
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-muted);
}

.rd-status-icon.is-warn {
  border-color: var(--zg-callout-warning-border);
  background-color: var(--zg-callout-warning-bg);
  color: var(--zg-callout-warning-title);
}

.rd-status-code {
  margin: 16px 0 0;
  font-family: var(--zg-font-mono);
  font-size: 12.5px;
  font-weight: 650;
  color: var(--zg-accent-text);
}

.rd-status-title {
  margin: 6px 0 0;
  font-size: 20px;
  font-weight: 660;
  letter-spacing: -0.02em;
  color: var(--zg-text-primary);
}

.rd-status-desc {
  margin: 10px 0 0;
  font-size: 13.5px;
  line-height: 1.65;
  color: var(--zg-text-muted);
  max-width: 360px;
}

.rd-status-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: 10px;
  margin-top: 24px;
}

.rd-btn-primary,
.rd-btn-secondary {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 36px;
  padding: 0 15px;
  border-radius: var(--zg-radius-md);
  font-family: var(--zg-font-sans);
  font-size: 13px;
  font-weight: 580;
  text-decoration: none;
  cursor: pointer;
  transition: background-color 140ms var(--zg-ease), border-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.rd-btn-primary {
  border: 0;
  background-color: var(--zg-accent);
  color: var(--zg-text-on-accent);
}

.rd-btn-primary:hover {
  background-color: var(--zg-accent-hover);
}

.rd-btn-secondary {
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-secondary);
}

.rd-btn-secondary:hover {
  border-color: var(--zg-border-strong);
  color: var(--zg-text-primary);
}

/* 空知识库与单篇文档错误 */
.rd-empty-book,
.rd-doc-error {
  display: flex;
  flex-direction: column;
  align-items: center;
  margin: 36px auto 0;
  padding: 52px 24px;
  border-radius: var(--zg-radius-xl);
  border: 1px dashed var(--zg-border-strong);
  background-color: var(--zg-bg-subtle);
  text-align: center;
}

.rd-empty-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 52px;
  height: 52px;
  border-radius: var(--zg-radius-lg);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  margin-bottom: 16px;
}

.rd-empty-title {
  margin: 0;
  font-size: 20px;
  font-weight: 660;
  color: var(--zg-text-primary);
}

.rd-empty-desc {
  margin: 10px 0 0;
  max-width: 440px;
  font-size: 14px;
  line-height: 1.65;
  color: var(--zg-text-secondary);
}

.rd-empty-sub {
  margin: 8px 0 0;
  font-size: 13px;
  color: var(--zg-text-faint);
}

/* 骨架屏 */
.rd-skel-sidebar,
.rd-skel-prose,
.rd-skel-toc {
  display: flex;
  flex-direction: column;
  gap: 11px;
  animation: rd-pulse 1.5s ease-in-out infinite;
}

.rd-skel-card {
  height: 68px;
  border-radius: var(--zg-radius-lg);
  background-color: var(--zg-bg-muted);
  margin-bottom: 10px;
}

.rd-skel-title {
  height: 32px;
  border-radius: 8px;
  background-color: var(--zg-bg-muted);
  margin: 6px 0;
}

.rd-skel-line {
  height: 14px;
  border-radius: 6px;
  background-color: var(--zg-bg-muted);
}

.rd-skel-sep {
  height: 1px;
  background-color: var(--zg-border-subtle);
  margin: 10px 0;
}

.rd-skel-block {
  height: 140px;
  border-radius: var(--zg-radius-lg);
  background-color: var(--zg-bg-muted);
  margin: 12px 0;
}

.w-35 { width: 35%; }
.w-45 { width: 45%; }
.w-55 { width: 55%; }
.w-60 { width: 60%; }
.w-65 { width: 65%; }
.w-70 { width: 70%; }
.w-75 { width: 75%; }
.w-78 { width: 78%; }
.w-80 { width: 80%; }
.w-85 { width: 85%; }
.w-88 { width: 88%; }
.w-90 { width: 90%; }
.w-92 { width: 92%; }
.w-95 { width: 95%; }
.w-100 { width: 100%; }
.mt-lg { margin-top: 12px; }

@keyframes rd-pulse {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.45; }
}

@media (max-width: 900px) {
  .rd-action-text {
    display: none;
  }

  .rd-edit-link {
    padding: 0 9px;
  }
}

@media (max-width: 520px) {
  .rd-action-pill {
    padding: 0 8px;
  }

  .rd-doc-title {
    font-size: 1.6rem;
  }
}
</style>
