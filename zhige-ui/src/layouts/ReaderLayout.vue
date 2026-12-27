<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ArrowLeft, BookOpen, Eye, FileText, Lock, Menu, Search, Shield, X } from 'lucide-vue-next'
import BrandMark from '@/components/common/BrandMark.vue'
import ThemeToggle from '@/components/common/ThemeToggle.vue'
import SearchModal from '@/components/common/SearchModal.vue'
import { BOOK_CATEGORY_LABELS, type BookCategory, type BookVisibility } from '@/types/kb'
import { formatCompactCount, isSafeMediaUrl } from '@/utils/kb'

const props = withDefaults(
  defineProps<{
    bookTitle: string
    bookId?: string
    bookSlug?: string
    bookAccessToken?: string
    authorUsername: string
    authorDisplayName?: string
    category?: string
    visibility?: BookVisibility
    docCount?: number
    viewCount?: number
    coverUrl?: string
    /** 隐藏左右栏（用于加密验证页、403/404/错误居中态） */
    hideSidebars?: boolean
    /** 是否展示左侧知识库信息头卡片 */
    showBookCard?: boolean
    /** 是否允许触发库内搜索（未授权/密码页关闭） */
    showSearch?: boolean
  }>(),
  {
    bookId: '',
    bookSlug: '',
    bookAccessToken: '',
    authorDisplayName: '',
    category: '',
    visibility: undefined,
    docCount: undefined,
    viewCount: undefined,
    coverUrl: '',
    hideSidebars: false,
    showBookCard: true,
    showSearch: true,
  },
)

const searchOpen = ref(false)
const sidebarOpen = ref(false)
const coverLoadError = ref(false)

watch(
  () => props.coverUrl,
  () => {
    coverLoadError.value = false
  },
)

const categoryLabel = computed(() => {
  if (!props.category) return ''
  return BOOK_CATEGORY_LABELS[props.category as BookCategory] ?? props.category
})

const safeCoverUrl = computed(() =>
  !coverLoadError.value && isSafeMediaUrl(props.coverUrl) ? props.coverUrl.trim() : null,
)

const bookRootPath = computed(() =>
  props.bookSlug
    ? `/@${encodeURIComponent(props.authorUsername)}/${encodeURIComponent(props.bookSlug)}`
    : '',
)

const authorPath = computed(() => `/@${encodeURIComponent(props.authorUsername)}`)

function closeSidebar(): void {
  sidebarOpen.value = false
}

function handleKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && sidebarOpen.value) {
    sidebarOpen.value = false
  }
}

watch(
  () => props.hideSidebars,
  (hidden) => {
    if (hidden) sidebarOpen.value = false
  },
)

watch(
  () => props.showSearch,
  (enabled) => {
    if (!enabled) searchOpen.value = false
  },
)

onMounted(() => {
  window.addEventListener('keydown', handleKeydown)
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', handleKeydown)
})

defineExpose({
  closeSidebar,
})
</script>

<template>
  <!-- 阅读端完全由 tokens.css 与 reader-prose.css 驱动，隔离后台组件库厚重样式 -->
  <div class="rd-shell">
    <header class="rd-header zg-glass-header">
      <div class="rd-header-inner">
        <div class="rd-header-left">
          <button
            v-if="!hideSidebars"
            type="button"
            class="rd-mobile-btn"
            aria-label="展开目录"
            @click="sidebarOpen = !sidebarOpen"
          >
            <Menu :size="17" />
          </button>

          <RouterLink to="/" class="rd-back-link" title="返回发现广场">
            <ArrowLeft :size="15" />
            <BrandMark :size="21" />
          </RouterLink>

          <span class="rd-divider" aria-hidden="true" />

          <div class="rd-book-crumb">
            <RouterLink v-if="bookRootPath" :to="bookRootPath" class="rd-book-name is-link">
              {{ bookTitle }}
            </RouterLink>
            <span v-else class="rd-book-name">{{ bookTitle }}</span>
            <RouterLink :to="authorPath" class="rd-author-link">
              @{{ authorDisplayName || authorUsername }}
            </RouterLink>
          </div>
        </div>

        <div class="rd-header-right">
          <button
            v-if="showSearch"
            type="button"
            class="rd-search-btn"
            @click="searchOpen = true"
          >
            <Search :size="14" />
            <span class="rd-search-label">库内检索...</span>
            <kbd class="rd-search-kbd">Ctrl K</kbd>
          </button>

          <slot name="topbar-actions" />

          <ThemeToggle />
        </div>
      </div>
    </header>

    <!-- 全画布居中模式（加密验证页、无权限、不存在等状态） -->
    <main v-if="hideSidebars" class="rd-standalone-main">
      <slot />
    </main>

    <!-- 标准现代 VuePress 三栏文档骨架 -->
    <template v-else>
      <div v-if="sidebarOpen" class="rd-backdrop" @click="sidebarOpen = false" />

      <div class="rd-body">
        <!-- 左侧边栏（知识库信息头卡片 + 多级目录树） -->
        <aside class="rd-sidebar" :class="{ 'is-open': sidebarOpen }" aria-label="知识库目录">
          <div class="rd-sidebar-mobile-head">
            <span class="rd-sidebar-mobile-title">{{ bookTitle }}</span>
            <button
              type="button"
              class="rd-mobile-btn"
              aria-label="关闭目录"
              @click="sidebarOpen = false"
            >
              <X :size="16" />
            </button>
          </div>

          <div class="rd-sidebar-scroll">
            <div v-if="showBookCard" class="rd-book-card">
              <div class="rd-book-card-head">
                <div class="rd-book-card-cover">
                  <img
                    v-if="safeCoverUrl"
                    :src="safeCoverUrl"
                    :alt="bookTitle"
                    @error="coverLoadError = true"
                  />
                  <BookOpen v-else :size="16" :stroke-width="1.8" />
                </div>

                <div class="rd-book-card-copy">
                  <div class="rd-book-card-title" :title="bookTitle">{{ bookTitle }}</div>
                  <div class="rd-book-card-badges">
                    <span v-if="categoryLabel" class="rd-meta-pill">{{ categoryLabel }}</span>
                    <span
                      v-if="visibility === 'PASSWORD'"
                      class="rd-meta-pill is-password"
                    >
                      <Lock :size="10" />
                      加密
                    </span>
                    <span
                      v-else-if="visibility === 'PRIVATE'"
                      class="rd-meta-pill is-private"
                    >
                      <Shield :size="10" />
                      私有
                    </span>
                  </div>
                </div>
              </div>

              <div v-if="docCount !== undefined || viewCount !== undefined" class="rd-book-card-stats">
                <span v-if="docCount !== undefined" class="rd-stat-item">
                  <FileText :size="12" />
                  {{ formatCompactCount(docCount) }} 篇
                </span>
                <span v-if="viewCount !== undefined" class="rd-stat-item">
                  <Eye :size="12" />
                  {{ formatCompactCount(viewCount) }} 阅读
                </span>
              </div>
            </div>

            <slot name="sidebar" :close-sidebar="closeSidebar" />
          </div>
        </aside>

        <!-- 中央正文区（最大 740px 读宽） -->
        <main class="rd-main">
          <div class="rd-content-wrap">
            <slot />
            <div class="rd-footer-slot">
              <slot name="footer" />
            </div>
          </div>
        </main>

        <!-- 右侧大纲（TOC 插槽，xl 及以上展示） -->
        <aside class="rd-toc" aria-label="本页目录">
          <div class="rd-toc-sticky">
            <slot name="toc" />
          </div>
        </aside>
      </div>
    </template>

    <SearchModal
      v-if="showSearch"
      v-model:open="searchOpen"
      :scope-label="bookTitle"
      :book-id="bookId"
      :book-name="bookTitle"
      :owner-username="authorUsername"
      :book-slug="bookSlug"
      :book-access-token="bookAccessToken"
    />
  </div>
</template>

<style scoped>
.rd-shell {
  min-height: 100vh;
  background-color: var(--zg-bg-canvas);
  color: var(--zg-text-primary);
  font-family: var(--zg-font-sans);
  transition: var(--zg-theme-transition);
}

.rd-header {
  position: sticky;
  top: 0;
  z-index: 40;
}

.rd-header-inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  height: 100%;
  max-width: 1480px;
  margin: 0 auto;
  padding: 0 20px;
}

.rd-header-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.rd-back-link {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 4px 6px;
  border-radius: var(--zg-radius-md);
  color: var(--zg-text-muted);
  transition: background-color 140ms var(--zg-ease), color 140ms var(--zg-ease);
}

.rd-back-link:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.rd-divider {
  width: 1px;
  height: 18px;
  background-color: var(--zg-border-default);
  flex-shrink: 0;
}

.rd-book-crumb {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
}

.rd-book-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--zg-text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  text-decoration: none;
}

.rd-book-name.is-link:hover {
  color: var(--zg-accent-text);
}

.rd-author-link {
  font-size: 12.5px;
  color: var(--zg-text-muted);
  white-space: nowrap;
  text-decoration: none;
  transition: color 140ms var(--zg-ease);
}

.rd-author-link:hover {
  color: var(--zg-accent-text);
}

.rd-header-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.rd-search-btn {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 34px;
  padding: 0 10px 0 12px;
  border-radius: var(--zg-radius-md);
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-muted);
  font-size: 13px;
  cursor: pointer;
  transition: border-color 140ms var(--zg-ease), color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease);
}

.rd-search-btn:hover {
  border-color: var(--zg-border-strong);
  color: var(--zg-text-primary);
}

.rd-search-label {
  padding-right: 14px;
}

.rd-search-kbd {
  display: inline-flex;
  align-items: center;
  padding: 2px 5px;
  border-radius: 5px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  font-family: var(--zg-font-mono);
  font-size: 10.5px;
  line-height: 1;
  color: var(--zg-text-faint);
}

.rd-mobile-btn {
  display: none;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border: 0;
  border-radius: var(--zg-radius-md);
  background: transparent;
  color: var(--zg-text-secondary);
  cursor: pointer;
}

.rd-mobile-btn:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.rd-standalone-main {
  min-height: calc(100vh - var(--zg-header-height));
}

.rd-backdrop {
  position: fixed;
  inset: 0;
  z-index: 45;
  background-color: var(--zg-overlay-bg);
}

/* 三栏主体 */
.rd-body {
  display: grid;
  grid-template-columns: var(--zg-sidebar-width) minmax(0, 1fr) var(--zg-toc-width);
  max-width: 1480px;
  margin: 0 auto;
  min-height: calc(100vh - var(--zg-header-height));
}

.rd-sidebar {
  position: sticky;
  top: var(--zg-header-height);
  height: calc(100vh - var(--zg-header-height));
  background-color: var(--zg-bg-subtle);
  border-right: 1px solid var(--zg-border-default);
  display: flex;
  flex-direction: column;
  transition: var(--zg-theme-transition);
}

.rd-sidebar-mobile-head {
  display: none;
}

.rd-sidebar-scroll {
  flex: 1;
  overflow-y: auto;
  padding: 18px 14px 36px;
}

/* 左侧知识库紧凑信息卡 */
.rd-book-card {
  margin-bottom: 18px;
  padding: 12px;
  border-radius: var(--zg-radius-lg);
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-soft);
}

.rd-book-card-head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.rd-book-card-cover {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  border-radius: 9px;
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  overflow: hidden;
  flex-shrink: 0;
  border: 1px solid var(--zg-border-subtle);
}

.rd-book-card-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.rd-book-card-copy {
  min-width: 0;
  flex: 1;
}

.rd-book-card-title {
  font-size: 13.5px;
  font-weight: 640;
  color: var(--zg-text-primary);
  line-height: 1.3;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.rd-book-card-badges {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px;
  margin-top: 4px;
}

.rd-meta-pill {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 1.5px 6.5px;
  border-radius: 999px;
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-muted);
  font-size: 10.5px;
  font-weight: 540;
  line-height: 1.4;
}

.rd-meta-pill.is-password {
  background-color: var(--zg-callout-warning-bg);
  color: var(--zg-callout-warning-title);
}

.rd-meta-pill.is-private {
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-secondary);
}

.rd-book-card-stats {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px solid var(--zg-border-subtle);
  font-size: 11.5px;
  color: var(--zg-text-faint);
}

.rd-stat-item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.rd-main {
  min-width: 0;
  padding: 40px clamp(20px, 5vw, 56px) 76px;
}

.rd-content-wrap {
  max-width: var(--zg-prose-max-width);
  margin: 0 auto;
}

.rd-footer-slot {
  margin-top: 52px;
}

.rd-toc {
  padding: 40px 20px 36px 8px;
}

.rd-toc-sticky {
  position: sticky;
  top: calc(var(--zg-header-height) + 32px);
  max-height: calc(100vh - var(--zg-header-height) - 64px);
  overflow-y: auto;
}

/* 与 Tailwind xl (1280px) 对齐：窄屏隐藏右侧 TOC */
@media (max-width: 1279px) {
  .rd-body {
    grid-template-columns: var(--zg-sidebar-width) minmax(0, 1fr);
  }
  .rd-toc {
    display: none;
  }
}

@media (max-width: 900px) {
  .rd-body {
    grid-template-columns: minmax(0, 1fr);
  }

  .rd-mobile-btn {
    display: inline-flex;
  }

  .rd-author-link,
  .rd-search-label,
  .rd-search-kbd {
    display: none;
  }

  .rd-search-btn {
    padding: 0;
    width: 34px;
    justify-content: center;
  }

  .rd-sidebar {
    position: fixed;
    top: 0;
    left: 0;
    z-index: 50;
    width: min(304px, 84vw);
    height: 100vh;
    transform: translateX(-100%);
    box-shadow: var(--zg-shadow-popover);
    transition: transform 220ms var(--zg-ease);
  }

  .rd-sidebar.is-open {
    transform: translateX(0);
  }

  .rd-sidebar-mobile-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    height: var(--zg-header-height);
    padding: 0 12px 0 16px;
    border-bottom: 1px solid var(--zg-border-default);
  }

  .rd-sidebar-mobile-title {
    font-size: 14px;
    font-weight: 600;
    color: var(--zg-text-primary);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .rd-main {
    padding: 28px 18px 56px;
  }
}
</style>
