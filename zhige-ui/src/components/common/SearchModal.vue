<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  AlertCircle,
  BookOpen,
  CornerDownLeft,
  FileText,
  FolderKanban,
  Globe,
  Loader2,
  RefreshCw,
  Search,
  Settings,
  ShieldCheck,
  Sparkles,
  X,
} from 'lucide-vue-next'
import { ApiError } from '@/api/http'
import { searchBook, searchPlaza } from '@/api/search'
import { useAuthStore } from '@/stores/auth'
import { ErrorCode } from '@/types/api'
import type { SearchHit } from '@/types/search'
import { readBookToken, removeBookToken } from '@/utils/bookToken'
import { formatRelativeTime } from '@/utils/kb'

type SearchScope = 'book' | 'plaza'

interface HighlightSegment {
  text: string
  match: boolean
}

interface QuickEntry {
  id: string
  title: string
  subtitle: string
  to: string
  icon: 'book' | 'workspace' | 'settings' | 'admin'
}

const props = withDefaults(
  defineProps<{
    open: boolean
    scopeLabel?: string
    bookId?: string
    bookName?: string
    ownerUsername?: string
    bookSlug?: string
    bookAccessToken?: string
    registerShortcut?: boolean
  }>(),
  {
    scopeLabel: '发现广场',
    bookId: '',
    bookName: '',
    ownerUsername: '',
    bookSlug: '',
    bookAccessToken: '',
    registerShortcut: true,
  },
)

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const router = useRouter()
const authStore = useAuthStore()

const query = ref('')
const activeScope = ref<SearchScope>(props.bookId ? 'book' : 'plaza')
const loading = ref(false)
const hasSearched = ref(false)
const errorMessage = ref('')
const passwordExpired = ref(false)
const hits = ref<SearchHit[]>([])
const total = ref(0)
const activeIndex = ref(0)
const inputRef = ref<HTMLInputElement | null>(null)
const listRef = ref<HTMLUListElement | null>(null)

let debounceTimer: number | null = null
let requestSeq = 0

const hasBookScope = computed(() => Boolean(props.bookId.trim()))
const effectiveBookLabel = computed(() => props.bookName.trim() || props.scopeLabel || '当前知识库')
const isBookScope = computed(() => hasBookScope.value && activeScope.value === 'book')

const placeholderText = computed(() =>
  isBookScope.value
    ? `在「${effectiveBookLabel.value}」中搜索文档...`
    : '搜索全站公开知识库与文档...',
)

const quickEntries = computed<QuickEntry[]>(() => {
  const base: QuickEntry[] = [
    {
      id: 'nav-plaza',
      title: '发现广场',
      subtitle: '浏览全站公开精选、热门与最新知识库',
      to: '/',
      icon: 'book',
    },
    {
      id: 'nav-workspace',
      title: '个人工作台',
      subtitle: '管理我的知识库、收藏与 30 天回收站',
      to: '/workspace',
      icon: 'workspace',
    },
    {
      id: 'nav-settings',
      title: '账号设置',
      subtitle: '编辑个人昵称、简介与密码安全',
      to: '/workspace/settings',
      icon: 'settings',
    },
  ]
  if (authStore.isAdmin) {
    base.push({
      id: 'nav-admin',
      title: '超管治理后台',
      subtitle: '用户治理、知识库审核推荐与系统开关',
      to: '/admin',
      icon: 'admin',
    })
  }
  return base
})

const showIdleState = computed(() => !query.value.trim() && !loading.value && !errorMessage.value)

const activeListLength = computed(() =>
  showIdleState.value ? quickEntries.value.length : hits.value.length,
)

function escapeRegExp(source: string): string {
  return source.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

/** 安全高亮分段：绝不使用 v-html，纯 Vue 文本节点 + <mark> 渲染 */
function splitHighlightSegments(text: string, rawQuery: string): HighlightSegment[] {
  if (!text) return []
  const tokens = Array.from(
    new Set(
      rawQuery
        .trim()
        .split(/\s+/)
        .filter((token) => token.length > 0),
    ),
  )
    .sort((a, b) => b.length - a.length)
    .slice(0, 8)

  if (tokens.length === 0) {
    return [{ text, match: false }]
  }

  const pattern = tokens.map(escapeRegExp).join('|')
  const regex = new RegExp(pattern, 'gi')
  const segments: HighlightSegment[] = []
  let lastIndex = 0
  let match = regex.exec(text)

  while (match !== null) {
    const start = match.index
    const value = match[0]
    if (!value) break
    if (start > lastIndex) {
      segments.push({ text: text.slice(lastIndex, start), match: false })
    }
    segments.push({ text: value, match: true })
    lastIndex = start + value.length
    match = regex.exec(text)
  }

  if (lastIndex < text.length) {
    segments.push({ text: text.slice(lastIndex), match: false })
  }

  return segments.length > 0 ? segments : [{ text, match: false }]
}

function clearDebounce(): void {
  if (debounceTimer !== null) {
    window.clearTimeout(debounceTimer)
    debounceTimer = null
  }
}

function resetSearchResults(): void {
  hits.value = []
  total.value = 0
  hasSearched.value = false
  errorMessage.value = ''
  passwordExpired.value = false
  activeIndex.value = 0
}

function resolveBookAccessToken(): string | undefined {
  if (props.bookAccessToken.trim()) {
    return props.bookAccessToken.trim()
  }
  if (props.ownerUsername.trim() && props.bookSlug.trim()) {
    return readBookToken(props.ownerUsername, props.bookSlug) ?? undefined
  }
  return undefined
}

async function runSearch(rawKeyword: string): Promise<void> {
  const kw = rawKeyword.trim()
  if (!kw) {
    requestSeq += 1
    loading.value = false
    resetSearchResults()
    return
  }

  const seq = ++requestSeq
  loading.value = true
  errorMessage.value = ''
  passwordExpired.value = false

  try {
    const result = isBookScope.value
      ? await searchBook(props.bookId, kw, resolveBookAccessToken(), 1, 12)
      : await searchPlaza(kw, 1, 12)

    if (seq !== requestSeq) return
    hits.value = result.hits
    total.value = result.total
    hasSearched.value = true
    activeIndex.value = 0
  } catch (error: unknown) {
    if (seq !== requestSeq) return
    hits.value = []
    total.value = 0
    hasSearched.value = true

    if (error instanceof ApiError) {
      if (error.code === ErrorCode.BOOK_PASSWORD_REQUIRED) {
        passwordExpired.value = true
        if (props.ownerUsername.trim() && props.bookSlug.trim()) {
          removeBookToken(props.ownerUsername, props.bookSlug)
        }
        errorMessage.value = '当前知识库的访问密码已变更或凭证已过期，请刷新页面重新验证后再检索。'
      } else {
        errorMessage.value = error.message || '检索服务暂不可用，请稍后重试。'
      }
    } else {
      errorMessage.value = '网络异常，未能完成检索请求。'
    }
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

function scheduleSearch(rawKeyword: string): void {
  clearDebounce()
  if (!rawKeyword.trim()) {
    requestSeq += 1
    loading.value = false
    resetSearchResults()
    return
  }
  loading.value = true
  errorMessage.value = ''
  passwordExpired.value = false
  debounceTimer = window.setTimeout(() => {
    debounceTimer = null
    void runSearch(rawKeyword)
  }, 250)
}

function switchScope(scope: SearchScope): void {
  if (activeScope.value === scope) return
  if (scope === 'book' && !hasBookScope.value) return
  activeScope.value = scope
  activeIndex.value = 0
  clearDebounce()
  if (query.value.trim()) {
    void runSearch(query.value)
  } else {
    resetSearchResults()
  }
  void nextTick(() => inputRef.value?.focus())
}

function retrySearch(): void {
  if (query.value.trim()) {
    void runSearch(query.value)
  }
}

function clearQuery(): void {
  query.value = ''
  clearDebounce()
  requestSeq += 1
  loading.value = false
  resetSearchResults()
  void nextTick(() => inputRef.value?.focus())
}

function closeModal(): void {
  clearDebounce()
  emit('update:open', false)
}

function navigateToHit(hit: SearchHit): void {
  closeModal()
  const path = `/@${encodeURIComponent(hit.ownerUsername)}/${encodeURIComponent(hit.bookSlug)}/${encodeURIComponent(hit.docSlug)}`
  void router.push(path)
}

function navigateToQuick(entry: QuickEntry): void {
  closeModal()
  void router.push(entry.to)
}

function scrollActiveItemIntoView(): void {
  void nextTick(() => {
    const activeEl = listRef.value?.querySelector<HTMLElement>('.search-item.is-active')
    activeEl?.scrollIntoView({ block: 'nearest' })
  })
}

function handleGlobalKeydown(event: KeyboardEvent): void {
  if (
    props.registerShortcut &&
    (event.ctrlKey || event.metaKey) &&
    event.key.toLowerCase() === 'k'
  ) {
    event.preventDefault()
    emit('update:open', !props.open)
    return
  }

  if (!props.open) return

  if (event.key === 'Escape') {
    event.preventDefault()
    closeModal()
  } else if (event.key === 'ArrowDown') {
    event.preventDefault()
    if (activeListLength.value > 0) {
      activeIndex.value = (activeIndex.value + 1) % activeListLength.value
      scrollActiveItemIntoView()
    }
  } else if (event.key === 'ArrowUp') {
    event.preventDefault()
    if (activeListLength.value > 0) {
      activeIndex.value =
        (activeIndex.value - 1 + activeListLength.value) % activeListLength.value
      scrollActiveItemIntoView()
    }
  } else if (event.key === 'Enter') {
    if (showIdleState.value) {
      const target = quickEntries.value[activeIndex.value]
      if (target) {
        event.preventDefault()
        navigateToQuick(target)
      }
      return
    }

    if (loading.value && hits.value.length === 0) return

    const targetHit = hits.value[activeIndex.value]
    if (targetHit) {
      event.preventDefault()
      navigateToHit(targetHit)
    } else if (query.value.trim()) {
      event.preventDefault()
      clearDebounce()
      void runSearch(query.value)
    }
  }
}

watch(
  () => props.open,
  async (opened) => {
    if (opened) {
      activeScope.value = hasBookScope.value ? 'book' : 'plaza'
      query.value = ''
      resetSearchResults()
      loading.value = false
      document.body.style.overflow = 'hidden'
      await nextTick()
      inputRef.value?.focus()
    } else {
      clearDebounce()
      requestSeq += 1
      loading.value = false
      document.body.style.overflow = ''
    }
  },
)

watch(
  () => props.bookId,
  (nextBookId) => {
    if (!nextBookId.trim() && activeScope.value === 'book') {
      activeScope.value = 'plaza'
    } else if (nextBookId.trim() && !props.open) {
      activeScope.value = 'book'
    }
  },
)

watch(query, (val) => {
  if (!props.open) return
  scheduleSearch(val)
})

onMounted(() => {
  window.addEventListener('keydown', handleGlobalKeydown)
})

onBeforeUnmount(() => {
  clearDebounce()
  requestSeq += 1
  window.removeEventListener('keydown', handleGlobalKeydown)
  document.body.style.overflow = ''
})
</script>

<template>
  <Teleport to="body">
    <Transition name="search-fade">
      <div
        v-if="open"
        class="search-backdrop"
        role="dialog"
        aria-modal="true"
        aria-label="全文检索"
        @click.self="closeModal"
      >
        <div class="search-panel">
          <!-- 输入栏 -->
          <div class="search-input-row">
            <Loader2 v-if="loading" :size="17" class="search-lead-icon is-spin" />
            <Search v-else :size="17" class="search-lead-icon" />

            <input
              ref="inputRef"
              v-model="query"
              type="text"
              class="search-input"
              :placeholder="placeholderText"
              autocomplete="off"
              spellcheck="false"
            />

            <button
              v-if="query"
              type="button"
              class="search-clear-btn"
              aria-label="清空关键词"
              @click="clearQuery"
            >
              清空
            </button>

            <span v-if="!hasBookScope" class="search-scope-badge">全站广场</span>

            <button
              type="button"
              class="search-close-btn"
              aria-label="关闭搜索"
              @click="closeModal"
            >
              <X :size="15" />
            </button>
          </div>

          <!-- 范围切换条（在知识库阅读页内提供） -->
          <div v-if="hasBookScope" class="search-scope-bar">
            <div class="search-scope-switch" role="tablist" aria-label="检索范围">
              <button
                type="button"
                role="tab"
                :aria-selected="activeScope === 'book'"
                class="search-scope-tab"
                :class="{ 'is-active': activeScope === 'book' }"
                @click="switchScope('book')"
              >
                <BookOpen :size="12.5" />
                <span class="search-scope-tab-text">当前知识库 · {{ effectiveBookLabel }}</span>
              </button>
              <button
                type="button"
                role="tab"
                :aria-selected="activeScope === 'plaza'"
                class="search-scope-tab"
                :class="{ 'is-active': activeScope === 'plaza' }"
                @click="switchScope('plaza')"
              >
                <Globe :size="12.5" />
                <span>全站广场</span>
              </button>
            </div>
          </div>

          <!-- 主体内容区 -->
          <div class="search-body">
            <!-- 错误态 -->
            <div v-if="errorMessage" class="search-error-banner" role="alert">
              <AlertCircle :size="15" class="search-error-icon" />
              <span class="search-error-text">{{ errorMessage }}</span>
              <button
                v-if="!passwordExpired"
                type="button"
                class="search-retry-btn"
                @click="retrySearch"
              >
                <RefreshCw :size="12" />
                重试
              </button>
            </div>

            <!-- 初始空输入：提示 + 快捷入口 -->
            <template v-else-if="showIdleState">
              <div class="search-tips">
                <Sparkles :size="13" class="search-tips-icon" />
                <span>
                  {{
                    isBookScope
                      ? '输入关键词检索当前知识库已发布文档的标题与正文，支持空格分隔多个词。'
                      : '输入关键词实时检索全站公开知识库文档，私有与加密内容均受权限隔离保护。'
                  }}
                </span>
              </div>

              <div class="search-section-label">快捷导航</div>
              <ul ref="listRef" class="search-list">
                <li
                  v-for="(item, idx) in quickEntries"
                  :key="item.id"
                  class="search-item"
                  :class="{ 'is-active': idx === activeIndex }"
                  @mouseenter="activeIndex = idx"
                  @click="navigateToQuick(item)"
                >
                  <span class="search-item-icon">
                    <BookOpen v-if="item.icon === 'book'" :size="15" />
                    <FolderKanban v-else-if="item.icon === 'workspace'" :size="15" />
                    <Settings v-else-if="item.icon === 'settings'" :size="15" />
                    <ShieldCheck v-else :size="15" />
                  </span>
                  <span class="search-item-text">
                    <span class="search-item-title">{{ item.title }}</span>
                    <span class="search-item-sub">{{ item.subtitle }}</span>
                  </span>
                  <CornerDownLeft v-if="idx === activeIndex" :size="14" class="search-enter-hint" />
                </li>
              </ul>
            </template>

            <!-- 首次检索加载中 -->
            <div v-else-if="loading && hits.length === 0" class="search-loading-state">
              <Loader2 :size="18" class="is-spin search-loading-icon" />
              <span>正在检索「{{ query.trim() }}」...</span>
            </div>

            <!-- 零结果 -->
            <div v-else-if="hasSearched && hits.length === 0" class="search-empty">
              <div class="search-empty-icon">
                <Search :size="18" />
              </div>
              <p class="search-empty-title">未找到与「{{ query.trim() }}」相关的文档</p>
              <p class="search-empty-desc">
                <template v-if="isBookScope">
                  可尝试减少关键词，或切换至全站公开广场继续检索。
                </template>
                <template v-else>
                  请尝试更简短的关键词或近义词，仅已公开发布且展示在广场的文档参与全站检索。
                </template>
              </p>
              <button
                v-if="isBookScope"
                type="button"
                class="search-empty-action"
                @click="switchScope('plaza')"
              >
                <Globe :size="13" />
                改在全站广场搜索
              </button>
            </div>

            <!-- 命中列表 -->
            <template v-else-if="hits.length > 0">
              <div class="search-meta-bar">
                <span>
                  找到 <strong>{{ total }}</strong> 条匹配结果
                  <template v-if="total > hits.length">（展示前 {{ hits.length }} 条）</template>
                </span>
                <span v-if="loading" class="search-refreshing">
                  <Loader2 :size="11.5" class="is-spin" />
                  更新中...
                </span>
              </div>

              <ul ref="listRef" class="search-list">
                <li
                  v-for="(hit, idx) in hits"
                  :key="`${hit.bookId}-${hit.docId}`"
                  class="search-item is-hit"
                  :class="{ 'is-active': idx === activeIndex }"
                  @mouseenter="activeIndex = idx"
                  @click="navigateToHit(hit)"
                >
                  <span class="search-item-icon is-doc">
                    <FileText :size="15" />
                  </span>
                  <span class="search-item-text">
                    <span class="search-item-title">
                      <template
                        v-for="(seg, segIdx) in splitHighlightSegments(hit.title, query)"
                        :key="segIdx"
                      >
                        <mark v-if="seg.match" class="search-mark">{{ seg.text }}</mark>
                        <span v-else>{{ seg.text }}</span>
                      </template>
                    </span>

                    <span v-if="hit.snippet" class="search-item-snippet">
                      <template
                        v-for="(seg, segIdx) in splitHighlightSegments(hit.snippet, query)"
                        :key="segIdx"
                      >
                        <mark v-if="seg.match" class="search-mark">{{ seg.text }}</mark>
                        <span v-else>{{ seg.text }}</span>
                      </template>
                    </span>

                    <span class="search-item-meta">
                      <span class="search-hit-book">{{ hit.bookName }}</span>
                      <span class="search-meta-dot">·</span>
                      <span class="search-hit-author">@{{ hit.ownerUsername }}</span>
                      <template v-if="hit.updatedAt">
                        <span class="search-meta-dot">·</span>
                        <span>{{ formatRelativeTime(hit.updatedAt) }}</span>
                      </template>
                    </span>
                  </span>
                  <CornerDownLeft v-if="idx === activeIndex" :size="14" class="search-enter-hint" />
                </li>
              </ul>
            </template>
          </div>

          <!-- 底部快捷键说明 -->
          <div class="search-footer">
            <span class="search-kbd-group"><kbd>↑</kbd><kbd>↓</kbd> 切换</span>
            <span class="search-kbd-group"><kbd>Enter</kbd> 打开</span>
            <span class="search-kbd-group"><kbd>Esc</kbd> 关闭</span>
            <span class="search-footer-right">
              {{ isBookScope ? '库内权限检索' : '全站公开检索' }}
            </span>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.search-backdrop {
  position: fixed;
  inset: 0;
  z-index: 120;
  display: flex;
  align-items: flex-start;
  justify-content: center;
  padding: min(11vh, 88px) 16px 16px;
  background-color: var(--zg-overlay-bg);
  backdrop-filter: blur(6px);
  -webkit-backdrop-filter: blur(6px);
}

.search-panel {
  width: 100%;
  max-width: 640px;
  border-radius: var(--zg-radius-xl);
  background-color: var(--zg-bg-elevated);
  border: 1px solid var(--zg-border-default);
  box-shadow: var(--zg-shadow-popover);
  overflow: hidden;
}

.search-input-row {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 54px;
  padding: 0 12px 0 16px;
  border-bottom: 1px solid var(--zg-border-default);
}

.search-lead-icon {
  color: var(--zg-text-muted);
  flex-shrink: 0;
}

.search-lead-icon.is-spin {
  color: var(--zg-accent);
}

.search-input {
  flex: 1;
  min-width: 0;
  height: 100%;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--zg-text-primary);
  font-size: 14.5px;
  font-family: var(--zg-font-sans);
}

.search-input::placeholder {
  color: var(--zg-text-faint);
}

.search-clear-btn {
  flex-shrink: 0;
  padding: 3px 8px;
  border: 0;
  border-radius: 6px;
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-secondary);
  font-size: 11.5px;
  cursor: pointer;
  transition: background-color 120ms var(--zg-ease), color 120ms var(--zg-ease);
}

.search-clear-btn:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.search-scope-badge {
  flex-shrink: 0;
  padding: 2px 8px;
  border-radius: 999px;
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-size: 11px;
  font-weight: 550;
}

.search-close-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--zg-text-muted);
  cursor: pointer;
  flex-shrink: 0;
}

.search-close-btn:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

/* 范围切换条 */
.search-scope-bar {
  padding: 8px 14px;
  border-bottom: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-subtle);
}

.search-scope-switch {
  display: inline-flex;
  max-width: 100%;
  padding: 3px;
  gap: 3px;
  border-radius: 9px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-muted);
}

.search-scope-tab {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
  height: 26px;
  padding: 0 10px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--zg-text-secondary);
  font-size: 12px;
  font-weight: 520;
  cursor: pointer;
  transition: background-color 140ms var(--zg-ease), color 140ms var(--zg-ease),
    box-shadow 140ms var(--zg-ease);
}

.search-scope-tab:hover:not(.is-active) {
  color: var(--zg-text-primary);
}

.search-scope-tab.is-active {
  background-color: var(--zg-bg-elevated);
  color: var(--zg-accent-text);
  box-shadow: var(--zg-shadow-soft);
}

.search-scope-tab-text {
  max-width: 240px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.search-body {
  max-height: min(60vh, 430px);
  overflow-y: auto;
  padding: 10px;
}

.search-tips {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  margin-bottom: 10px;
  padding: 8px 11px;
  border-radius: var(--zg-radius-md);
  background-color: var(--zg-bg-subtle);
  border: 1px solid var(--zg-border-subtle);
  color: var(--zg-text-muted);
  font-size: 12px;
  line-height: 1.5;
}

.search-tips-icon {
  color: var(--zg-accent-text);
  flex-shrink: 0;
  margin-top: 2px;
}

.search-section-label {
  padding: 2px 10px 6px;
  font-size: 11px;
  font-weight: 600;
  color: var(--zg-text-faint);
  letter-spacing: 0.02em;
}

.search-meta-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 2px 10px 8px;
  font-size: 11.5px;
  color: var(--zg-text-muted);
}

.search-meta-bar strong {
  font-family: var(--zg-font-mono);
  font-weight: 600;
  color: var(--zg-text-primary);
}

.search-refreshing {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--zg-accent-text);
}

.search-error-banner {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  border-radius: var(--zg-radius-md);
  border: 1px solid var(--zg-callout-danger-border);
  background-color: var(--zg-callout-danger-bg);
  color: var(--zg-callout-danger-title);
  font-size: 12.5px;
  line-height: 1.5;
}

.search-error-icon {
  flex-shrink: 0;
}

.search-error-text {
  flex: 1;
  min-width: 0;
}

.search-retry-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
  height: 26px;
  padding: 0 9px;
  border-radius: 6px;
  border: 1px solid var(--zg-callout-danger-border);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-callout-danger-title);
  font-size: 12px;
  font-weight: 550;
  cursor: pointer;
}

.search-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
  list-style: none;
  margin: 0;
  padding: 0;
}

.search-item {
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 9px 10px;
  border-radius: var(--zg-radius-md);
  cursor: pointer;
  transition: background-color 120ms var(--zg-ease);
}

.search-item.is-hit {
  align-items: flex-start;
  padding: 10px 11px;
}

.search-item.is-active {
  background-color: var(--zg-accent-soft);
}

.search-item-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 8px;
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-secondary);
  flex-shrink: 0;
}

.search-item-icon.is-doc {
  margin-top: 1px;
}

.search-item.is-active .search-item-icon {
  background-color: var(--zg-accent-soft-hover);
  color: var(--zg-accent-text);
}

.search-item-text {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
  gap: 2px;
}

.search-item-title {
  font-size: 13.5px;
  font-weight: 580;
  color: var(--zg-text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.search-item-sub {
  font-size: 12px;
  color: var(--zg-text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.search-item-snippet {
  font-size: 12.5px;
  line-height: 1.5;
  color: var(--zg-text-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.search-item-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px;
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--zg-text-faint);
}

.search-hit-book {
  color: var(--zg-text-muted);
  font-weight: 520;
}

.search-hit-author {
  font-family: var(--zg-font-mono);
  font-size: 11px;
}

.search-meta-dot {
  opacity: 0.6;
}

.search-mark {
  background-color: var(--zg-accent-soft-hover);
  color: var(--zg-accent-text);
  border-radius: 3px;
  padding: 0 2px;
  font-weight: 600;
}

.search-enter-hint {
  color: var(--zg-accent);
  flex-shrink: 0;
  margin-top: 6px;
}

.search-loading-state {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 9px;
  padding: 36px 16px;
  font-size: 13.5px;
  color: var(--zg-text-muted);
}

.search-loading-icon {
  color: var(--zg-accent);
}

.search-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 32px 18px;
  text-align: center;
}

.search-empty-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: 10px;
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-faint);
}

.search-empty-title {
  margin: 12px 0 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--zg-text-primary);
}

.search-empty-desc {
  margin: 5px 0 0;
  max-width: 380px;
  font-size: 12.5px;
  line-height: 1.55;
  color: var(--zg-text-muted);
}

.search-empty-action {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-top: 14px;
  height: 30px;
  padding: 0 12px;
  border-radius: 7px;
  border: 1px solid var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-size: 12px;
  font-weight: 560;
  cursor: pointer;
  transition: background-color 120ms var(--zg-ease);
}

.search-empty-action:hover {
  background-color: var(--zg-accent-soft-hover);
}

.search-footer {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 9px 16px;
  border-top: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-subtle);
  font-size: 11.5px;
  color: var(--zg-text-faint);
}

.search-kbd-group {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.search-footer-right {
  margin-left: auto;
  font-size: 11px;
}

.search-footer kbd {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 18px;
  height: 18px;
  padding: 0 4px;
  border-radius: 4px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  font-family: var(--zg-font-mono);
  font-size: 10.5px;
  color: var(--zg-text-secondary);
}

.is-spin {
  animation: search-spin 0.8s linear infinite;
}

@keyframes search-spin {
  to {
    transform: rotate(360deg);
  }
}

.search-fade-enter-active,
.search-fade-leave-active {
  transition: opacity 160ms var(--zg-ease);
}

.search-fade-enter-from,
.search-fade-leave-to {
  opacity: 0;
}
</style>
