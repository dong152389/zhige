<script setup lang="ts">
/**
 * 全局快捷检索弹窗组件（支持 Ctrl+K / Cmd+K 唤起）。
 * 基于后端检索接口执行防抖查询，使用纯 Vue 文本节点分段高亮关键词以杜绝 XSS 风险。
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  AlertCircle,
  BookOpen,
  CornerDownLeft,
  FileText,
  Home,
  Loader2,
  Lock,
  RefreshCw,
  Search,
  Settings,
  Sparkles,
  Trash2,
  X,
} from 'lucide-vue-next'
import { ApiError } from '@/api/http'
import { searchNotes } from '@/api/search'
import { useAuthStore } from '@/stores/auth'
import type { SearchHit } from '@/types/search'
import { formatRelativeTime } from '@/utils/format'

/** 搜索结果关键词高亮分段结构。 */
interface HighlightSegment {
  text: string
  match: boolean
}

/** 空输入态下展示的快捷导航入口定义。 */
interface QuickEntry {
  id: string
  title: string
  subtitle: string
  to: string
  icon: 'home' | 'notes' | 'recycle' | 'settings'
}

const props = withDefaults(
  defineProps<{
    open: boolean
    registerShortcut?: boolean
  }>(),
  {
    registerShortcut: true,
  },
)

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const router = useRouter()
const authStore = useAuthStore()

const query = ref('')
const loading = ref(false)
const hasSearched = ref(false)
const errorMessage = ref('')
const hits = ref<SearchHit[]>([])
const total = ref(0)
const activeIndex = ref(0)
const inputRef = ref<HTMLInputElement | null>(null)
const listRef = ref<HTMLUListElement | null>(null)

let debounceTimer: number | null = null
let requestSeq = 0

const quickEntries = computed<QuickEntry[]>(() => {
  const base: QuickEntry[] = [
    {
      id: 'nav-home',
      title: '首页',
      subtitle: '浏览站点导览与最新发布文章',
      to: '/',
      icon: 'home',
    },
    {
      id: 'nav-notes',
      title: '全部笔记',
      subtitle: '进入三栏目录树与文章阅读',
      to: '/notes',
      icon: 'notes',
    },
  ]
  if (authStore.isAuthenticated) {
    base.push(
      {
        id: 'nav-recycle',
        title: '回收站',
        subtitle: '查看并恢复 30 天内删除的文档或目录',
        to: '/recycle',
        icon: 'recycle',
      },
      {
        id: 'nav-settings',
        title: '站点与账号设置',
        subtitle: '修改站点名称、标语、上传上限与登录密码',
        to: '/settings',
        icon: 'settings',
      },
    )
  }
  return base
})

const showIdleState = computed(() => !query.value.trim() && !loading.value && !errorMessage.value)

const activeListLength = computed(() =>
  showIdleState.value ? quickEntries.value.length : hits.value.length,
)

/**
 * 转义正则表达式中的特殊元字符，避免用户输入破坏匹配规则。
 *
 * @param source 原始关键词片段
 * @returns 转义后的安全正则文本
 */
function escapeRegExp(source: string): string {
  return source.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

/**
 * 将文本按查询关键词切分为安全的高亮分段数组，绝不使用 v-html 渲染。
 *
 * @param text 待高亮的原始标题或摘要文本
 * @param rawQuery 用户输入的原始检索关键词串
 * @returns 带有匹配标记的分段数组
 */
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

/** 清理待执行的防抖检索定时器。 */
function clearDebounce(): void {
  if (debounceTimer !== null) {
    window.clearTimeout(debounceTimer)
    debounceTimer = null
  }
}

/** 重置检索结果、错误状态与键盘高亮索引。 */
function resetSearchResults(): void {
  hits.value = []
  total.value = 0
  hasSearched.value = false
  errorMessage.value = ''
  activeIndex.value = 0
}

/**
 * 调用后端接口执行全文检索，并利用请求序号丢弃过期响应。
 *
 * @param rawKeyword 原始搜索关键词
 * @returns 异步检索完成后的 Promise
 */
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

  try {
    const result = await searchNotes(kw, 1, 12)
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
    errorMessage.value =
      error instanceof ApiError
        ? error.message || '检索服务暂不可用，请稍后重试。'
        : '网络异常，未能完成检索请求。'
  } finally {
    if (seq === requestSeq) {
      loading.value = false
    }
  }
}

/**
 * 对输入关键词进行 240ms 防抖调度后触发检索请求。
 *
 * @param rawKeyword 最新输入的搜索关键词
 */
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
  debounceTimer = window.setTimeout(() => {
    debounceTimer = null
    void runSearch(rawKeyword)
  }, 240)
}

/** 使用当前关键词重新发起一次检索请求。 */
function retrySearch(): void {
  if (query.value.trim()) {
    void runSearch(query.value)
  }
}

/** 清空输入关键词并重置搜索状态，同时恢复输入框聚焦。 */
function clearQuery(): void {
  query.value = ''
  clearDebounce()
  requestSeq += 1
  loading.value = false
  resetSearchResults()
  void nextTick(() => inputRef.value?.focus())
}

/** 关闭搜索弹窗并清理未完成的防抖定时器。 */
function closeModal(): void {
  clearDebounce()
  emit('update:open', false)
}

/**
 * 关闭弹窗并跳转至选中的检索命中文章。
 *
 * @param hit 目标检索命中记录
 */
function navigateToHit(hit: SearchHit): void {
  closeModal()
  void router.push(`/notes/${encodeURIComponent(hit.slug)}`)
}

/**
 * 关闭弹窗并跳转至选中的快捷导航入口。
 *
 * @param entry 目标快捷导航项
 */
function navigateToQuick(entry: QuickEntry): void {
  closeModal()
  void router.push(entry.to)
}

/** 在键盘切换选中项后确保高亮条目滚入可视区域。 */
function scrollActiveItemIntoView(): void {
  void nextTick(() => {
    const activeEl = listRef.value?.querySelector<HTMLElement>('.search-item.is-active')
    activeEl?.scrollIntoView({ block: 'nearest' })
  })
}

/**
 * 处理全局键盘事件，包括 Ctrl+K/Cmd+K 快捷开关与弹窗内方向键、回车、Esc 操作。
 *
 * @param event 原生键盘事件对象
 */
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
        aria-label="搜索笔记"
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
              placeholder="搜索已发布的文章标题与正文..."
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

            <span class="search-scope-badge">
              {{ authStore.isAuthenticated ? '全库检索' : '公开检索' }}
            </span>

            <button
              type="button"
              class="search-close-btn"
              aria-label="关闭搜索"
              @click="closeModal"
            >
              <X :size="15" />
            </button>
          </div>

          <!-- 主体内容区 -->
          <div class="search-body">
            <!-- 错误态 -->
            <div v-if="errorMessage" class="search-error-banner" role="alert">
              <AlertCircle :size="15" class="search-error-icon" />
              <span class="search-error-text">{{ errorMessage }}</span>
              <button type="button" class="search-retry-btn" @click="retrySearch">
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
                    authStore.isAuthenticated
                      ? '输入关键词检索全部已发布笔记（含私密文章），支持空格分隔多词。'
                      : '输入关键词实时检索已公开发布的文章，私密文章与草稿仅站长可见。'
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
                    <Home v-if="item.icon === 'home'" :size="15" />
                    <BookOpen v-else-if="item.icon === 'notes'" :size="15" />
                    <Trash2 v-else-if="item.icon === 'recycle'" :size="15" />
                    <Settings v-else :size="15" />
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
              <p class="search-empty-title">未找到与「{{ query.trim() }}」相关的笔记</p>
              <p class="search-empty-desc">
                请尝试更简短的关键词或近义词；仅已发布的文章参与全文检索。
              </p>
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
                  :key="hit.docId"
                  class="search-item is-hit"
                  :class="{ 'is-active': idx === activeIndex }"
                  @mouseenter="activeIndex = idx"
                  @click="navigateToHit(hit)"
                >
                  <span class="search-item-icon is-doc">
                    <FileText :size="15" />
                  </span>
                  <span class="search-item-text">
                    <span class="search-item-title-row">
                      <span class="search-item-title">
                        <template
                          v-for="(seg, segIdx) in splitHighlightSegments(hit.title, query)"
                          :key="segIdx"
                        >
                          <mark v-if="seg.match" class="search-mark">{{ seg.text }}</mark>
                          <span v-else>{{ seg.text }}</span>
                        </template>
                      </span>
                      <span
                        v-if="authStore.isAuthenticated && hit.visibility === 'PRIVATE'"
                        class="search-private-pill"
                      >
                        <Lock :size="10" />
                        私密
                      </span>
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
                      <span class="search-hit-slug">/notes/{{ hit.slug }}</span>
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
              {{ authStore.isAuthenticated ? '站长全库检索' : '公开文章检索' }}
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
  max-width: 620px;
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

.search-item-title-row {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
}

.search-item-title {
  font-size: 13.5px;
  font-weight: 580;
  color: var(--zg-text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.search-private-pill {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 1px 6px;
  border-radius: 999px;
  border: 1px solid var(--zg-callout-warning-border);
  background-color: var(--zg-callout-warning-bg);
  color: var(--zg-callout-warning-title);
  font-size: 10.5px;
  font-weight: 550;
  flex-shrink: 0;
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

.search-hit-slug {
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
