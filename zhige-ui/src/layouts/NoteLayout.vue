<script setup lang="ts">
/**
 * 笔记阅读与原地编辑三栏骨架布局组件。
 * 组织顶部导航栏、桌面端可折叠左侧目录树、中间正文或编辑器主区域、右侧大纲栏，
 * 以及移动端/窄屏的左侧目录抽屉、吸顶大纲触发条与右侧滑出大纲抽屉。
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import {
  ArrowUp,
  ChevronRight,
  List,
  PanelLeftClose,
  PanelLeftOpen,
  X,
} from 'lucide-vue-next'
import SearchModal from '@/components/common/SearchModal.vue'
import SiteFooter from '@/components/common/SiteFooter.vue'
import SiteHeader from '@/components/common/SiteHeader.vue'
import { useAiStore } from '@/stores/ai'

const props = withDefaults(
  defineProps<{
    /** 当前是否处于原地编辑态。 */
    editing?: boolean
    /** 是否隐藏大纲区域（无大纲或编辑态时生效）。 */
    hideToc?: boolean
    /** 桌面端左侧目录栏是否已收起。 */
    sidebarCollapsed?: boolean
    /** 当前正文滚动激活的章节标题，用于在窄屏吸顶大纲条实时展示阅读位置。 */
    activeTocTitle?: string
    /** 当前文章的大纲标题总数，用于在窄屏大纲抽屉头部展示。 */
    tocCount?: number
  }>(),
  {
    editing: false,
    hideToc: false,
    sidebarCollapsed: false,
    activeTocTitle: '',
    tocCount: 0,
  },
)

const emit = defineEmits<{
  (e: 'toggle-sidebar'): void
}>()

const route = useRoute()
const aiStore = useAiStore()
const searchOpen = ref(false)
const mobileDrawerOpen = ref(false)
const mobileTocOpen = ref(false)
let xlMediaQuery: MediaQueryList | null = null

/** 右侧 AI 分栏停靠展开时，自动让出桌面大纲栏位并将大纲收至顶部吸顶轻条 */
const aiDocked = computed(() => !props.editing && aiStore.meta.enabled && aiStore.isDockedOpen)

/** 切换移动端左侧目录抽屉，打开时自动互斥关闭右侧大纲抽屉。 */
function toggleMobileSidebar(): void {
  const next = !mobileDrawerOpen.value
  mobileDrawerOpen.value = next
  if (next) {
    mobileTocOpen.value = false
  }
}

/** 切换窄屏右侧大纲抽屉，打开时自动互斥关闭左侧目录抽屉。 */
function toggleMobileToc(): void {
  if (props.editing || props.hideToc) return
  const next = !mobileTocOpen.value
  mobileTocOpen.value = next
  if (next) {
    mobileDrawerOpen.value = false
  }
}

/** 关闭窄屏右侧大纲抽屉。 */
function closeMobileToc(): void {
  mobileTocOpen.value = false
}

/** 桌面端大纲插槽使用的空关闭回调占位函数。 */
function noopClose(): void {
  // 桌面端右侧常驻大纲栏无需关闭操作
}

/** 关闭右侧大纲抽屉并平滑滚动至页面顶部。 */
function scrollToPageTop(): void {
  closeMobileToc()
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

/**
 * 监听全局键盘按键，按下 Escape 时关闭已展开的移动端目录或大纲抽屉。
 *
 * @param event 原生键盘事件
 */
function handleKeydown(event: KeyboardEvent): void {
  if (event.key !== 'Escape') return
  if (mobileTocOpen.value) {
    mobileTocOpen.value = false
  }
  if (mobileDrawerOpen.value) {
    mobileDrawerOpen.value = false
  }
}

/** 视口宽度扩展至桌面 xl（1280px）及以上且未停靠 AI 分栏时自动收起大纲抽屉。 */
function handleXlMediaChange(event: MediaQueryListEvent): void {
  if (event.matches && !aiDocked.value) {
    mobileTocOpen.value = false
  }
}

watch(
  () => route.fullPath,
  () => {
    mobileDrawerOpen.value = false
    mobileTocOpen.value = false
  },
)

watch(
  () => [props.editing, props.hideToc],
  ([editing, hideToc]) => {
    if (editing || hideToc) {
      mobileTocOpen.value = false
    }
  },
)

onMounted(() => {
  document.addEventListener('keydown', handleKeydown)
  if (typeof window.matchMedia === 'function') {
    xlMediaQuery = window.matchMedia('(min-width: 1280px)')
    xlMediaQuery.addEventListener('change', handleXlMediaChange)
  }
})

onBeforeUnmount(() => {
  document.removeEventListener('keydown', handleKeydown)
  xlMediaQuery?.removeEventListener('change', handleXlMediaChange)
  xlMediaQuery = null
})
</script>

<template>
  <div class="min-h-screen flex flex-col bg-canvas text-ink-primary">
    <SiteHeader
      show-sidebar-toggle
      fluid
      @open-search="searchOpen = true"
      @toggle-sidebar="toggleMobileSidebar"
    />

    <!-- 三栏阅读 / 原地编辑骨架 -->
    <div
      class="nl-shell w-full flex-1"
      :class="{
        'is-editing': editing,
        'is-sidebar-collapsed': sidebarCollapsed,
        'is-toc-hidden': hideToc,
        'is-ai-docked': aiDocked,
      }"
    >
      <!-- 左栏：桌面常驻目录树 -->
      <aside
        class="nl-sidebar hidden lg:block"
        :class="{ 'is-collapsed': sidebarCollapsed }"
      >
        <div class="nl-sticky-rail">
          <slot name="sidebar" />
        </div>
      </aside>

      <!-- 中栏容器：窄屏/AI停靠时吸顶大纲条 + 正文阅读或原地编辑器 -->
      <div class="nl-main-col">
        <!-- 窄屏（< xl）或右侧 AI 分栏停靠时的吸顶本页大纲条 -->
        <div
          v-if="!editing && !hideToc"
          class="nl-mobile-toc-bar"
          :class="{ 'xl:hidden': !aiDocked }"
        >
          <button
            type="button"
            class="nl-mobile-toc-trigger"
            :aria-expanded="mobileTocOpen"
            aria-controls="nl-mobile-toc-drawer"
            aria-label="打开本页大纲"
            @click="toggleMobileToc"
          >
            <span class="nl-mobile-toc-current">
              <List :size="14" :stroke-width="1.95" class="nl-mobile-toc-icon" />
              <span class="truncate">{{ activeTocTitle || '本页大纲' }}</span>
            </span>
            <span class="nl-mobile-toc-action">
              <span>{{ activeTocTitle ? '大纲' : '展开' }}</span>
              <ChevronRight :size="13.5" :stroke-width="2" class="nl-mobile-toc-chevron" />
            </span>
          </button>
        </div>

        <!-- 中栏：正文阅读或原地编辑器 -->
        <main class="nl-main" :class="{ 'is-editing': editing }">
          <!-- 桌面端左侧目录折叠 / 展开按钮 -->
          <div v-if="!editing" class="nl-fold-anchor hidden lg:block">
            <button
              type="button"
              class="nl-fold-btn"
              :class="{ 'is-collapsed': sidebarCollapsed }"
              :title="sidebarCollapsed ? '展开左侧目录' : '收起左侧目录'"
              :aria-label="sidebarCollapsed ? '展开左侧目录' : '收起左侧目录'"
              :aria-pressed="sidebarCollapsed"
              @click="emit('toggle-sidebar')"
            >
              <PanelLeftOpen v-if="sidebarCollapsed" :size="15" :stroke-width="1.85" />
              <PanelLeftClose v-else :size="15" :stroke-width="1.85" />
            </button>
          </div>

          <slot />
        </main>
      </div>

      <!-- 右栏：大纲（阅读态且 xl 宽度以上且未停靠 AI 分栏时可见；隐藏时仍挂载以持续同步阅读进度） -->
      <aside
        v-if="!editing && !hideToc"
        class="nl-toc hidden"
        :class="{ 'xl:block': !aiDocked }"
      >
        <div class="nl-sticky-rail">
          <slot name="toc" :in-drawer="false" :close="noopClose" />
        </div>
      </aside>
    </div>

    <!-- 全站极简页脚（编辑态下隐藏，保持沉浸式全屏编辑体验） -->
    <SiteFooter v-if="!editing" fluid />

    <!-- 移动端左侧目录抽屉 -->
    <Teleport to="body">
      <Transition name="nl-drawer-fade">
        <div
          v-if="mobileDrawerOpen"
          class="nl-drawer-backdrop lg:hidden"
          role="dialog"
          aria-modal="true"
          aria-label="目录导航"
          @click.self="mobileDrawerOpen = false"
        >
          <aside class="nl-drawer-panel">
            <div class="nl-drawer-head">
              <span class="text-[13px] font-semibold text-ink-primary">目录导航</span>
              <button
                type="button"
                class="nl-drawer-close"
                aria-label="关闭目录"
                @click="mobileDrawerOpen = false"
              >
                <X :size="16" />
              </button>
            </div>
            <div class="nl-drawer-body">
              <slot name="sidebar" />
            </div>
          </aside>
        </div>
      </Transition>
    </Teleport>

    <!-- 手机端 / 窄屏 / AI 停靠时的右侧大纲抽屉 -->
    <Teleport to="body">
      <Transition name="nl-toc-drawer">
        <div
          v-if="mobileTocOpen && !editing && !hideToc"
          id="nl-mobile-toc-drawer"
          class="nl-drawer-backdrop"
          :class="{ 'xl:hidden': !aiDocked }"
          role="dialog"
          aria-modal="true"
          aria-label="本页大纲"
          @click.self="closeMobileToc"
        >
          <aside class="nl-drawer-panel is-right">
            <div class="nl-drawer-head">
              <div class="flex min-w-0 items-center gap-2">
                <List :size="14" :stroke-width="1.95" class="shrink-0 text-ink-faint" />
                <span class="text-[13px] font-semibold text-ink-primary">本页大纲</span>
                <span v-if="tocCount > 0" class="nl-drawer-count">{{ tocCount }}</span>
              </div>
              <button
                type="button"
                class="nl-drawer-close"
                aria-label="关闭大纲"
                @click="closeMobileToc"
              >
                <X :size="16" />
              </button>
            </div>
            <div class="nl-drawer-body nl-toc-drawer-body">
              <slot name="toc" :in-drawer="true" :close="closeMobileToc" />
            </div>
            <div class="nl-drawer-foot">
              <button
                type="button"
                class="nl-back-top-btn"
                @click="scrollToPageTop"
              >
                <ArrowUp :size="13.5" :stroke-width="1.9" />
                <span>回到顶部</span>
              </button>
            </div>
          </aside>
        </div>
      </Transition>
    </Teleport>

    <SearchModal v-model:open="searchOpen" />
  </div>
</template>

<style scoped>
.nl-shell {
  --zg-mobile-toc-bar-height: 42px;
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  width: 100%;
}

.nl-shell.is-editing,
.nl-shell.is-toc-hidden {
  --zg-mobile-toc-bar-height: 0px;
}

@media (min-width: 1024px) {
  .nl-shell {
    grid-template-columns: var(--zg-sidebar-width) minmax(0, 1fr);
  }

  .nl-shell.is-sidebar-collapsed {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (min-width: 1280px) {
  .nl-shell {
    --zg-mobile-toc-bar-height: 0px;
  }

  .nl-shell.is-ai-docked:not(.is-editing):not(.is-toc-hidden) {
    --zg-mobile-toc-bar-height: 42px;
  }

  .nl-shell:not(.is-editing):not(.is-toc-hidden):not(.is-ai-docked) {
    grid-template-columns: var(--zg-sidebar-width) minmax(0, 1fr) var(--zg-toc-width);
  }

  .nl-shell.is-sidebar-collapsed:not(.is-editing):not(.is-toc-hidden):not(.is-ai-docked) {
    grid-template-columns: minmax(0, 1fr) var(--zg-toc-width);
  }
}

.nl-sidebar {
  border-right: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  transition: var(--zg-theme-transition);
}

.nl-sidebar.is-collapsed {
  display: none !important;
}

.nl-toc {
  background-color: var(--zg-bg-canvas);
}

.nl-sticky-rail {
  position: sticky;
  top: var(--zg-header-height);
  height: calc(100vh - var(--zg-header-height));
  overflow-y: auto;
  padding: 20px 14px 36px;
}

.nl-toc .nl-sticky-rail {
  padding: 26px 24px 36px 14px;
}

.nl-main-col {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

/* 手机端 / 窄屏吸顶大纲触发条 */
.nl-mobile-toc-bar {
  position: sticky;
  top: var(--zg-header-height);
  z-index: 30;
  height: var(--zg-mobile-toc-bar-height);
  background-color: var(--zg-header-bg);
  backdrop-filter: saturate(185%) blur(14px);
  -webkit-backdrop-filter: saturate(185%) blur(14px);
  border-bottom: 1px solid var(--zg-border-subtle);
  transition: var(--zg-theme-transition);
}

.nl-mobile-toc-trigger {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
  height: 100%;
  padding: 0 16px;
  border: 0;
  background: transparent;
  color: var(--zg-text-secondary);
  font-size: 12.5px;
  cursor: pointer;
  transition: background-color 140ms var(--zg-ease), color 140ms var(--zg-ease);
}

@media (min-width: 640px) {
  .nl-mobile-toc-trigger {
    padding: 0 24px;
  }
}

@media (min-width: 1024px) {
  .nl-mobile-toc-trigger {
    padding: 0 36px;
  }
}

.nl-mobile-toc-trigger:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.nl-mobile-toc-trigger:focus-visible {
  outline: 2px solid var(--zg-accent-border);
  outline-offset: -2px;
}

.nl-mobile-toc-current {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
  flex: 1;
  font-weight: 520;
  color: var(--zg-text-primary);
  text-align: left;
}

.nl-mobile-toc-icon {
  flex-shrink: 0;
  color: var(--zg-accent-text);
}

.nl-mobile-toc-action {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
  padding: 3px 8px 3px 9px;
  border-radius: 999px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  font-size: 11.5px;
  font-weight: 540;
  color: var(--zg-text-muted);
  transition: border-color 140ms var(--zg-ease), color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease);
}

.nl-mobile-toc-trigger:hover .nl-mobile-toc-action {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.nl-mobile-toc-chevron {
  opacity: 0.8;
}

.nl-main {
  position: relative;
  flex: 1;
  min-width: 0;
  padding: 24px 20px 72px;
}

@media (min-width: 640px) {
  .nl-main {
    padding: 30px 36px 80px;
  }
}

@media (min-width: 1280px) {
  .nl-main {
    padding: 34px 44px 88px;
  }
}

@media (min-width: 1536px) {
  .nl-main {
    padding: 38px 56px 96px;
  }
}

.nl-fold-anchor {
  position: sticky;
  top: calc(var(--zg-header-height) + var(--zg-mobile-toc-bar-height, 0px) + 14px);
  height: 0;
  overflow: visible;
  z-index: 20;
  pointer-events: none;
}

.nl-fold-btn {
  pointer-events: auto;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  margin-left: -24px;
  border-radius: 7px;
  border: 1px solid transparent;
  background-color: transparent;
  color: var(--zg-text-faint);
  cursor: pointer;
  transition: background-color 140ms var(--zg-ease), border-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease), box-shadow 140ms var(--zg-ease);
}

@media (min-width: 1280px) {
  .nl-fold-btn {
    margin-left: -32px;
  }
}

@media (min-width: 1536px) {
  .nl-fold-btn {
    margin-left: -42px;
  }
}

.nl-fold-btn:hover {
  background-color: var(--zg-bg-hover);
  border-color: var(--zg-border-default);
  color: var(--zg-text-primary);
}

.nl-fold-btn.is-collapsed {
  background-color: var(--zg-bg-elevated);
  border-color: var(--zg-border-default);
  color: var(--zg-text-secondary);
  box-shadow: var(--zg-shadow-soft), var(--zg-specular-top);
}

.nl-fold-btn.is-collapsed:hover {
  border-color: var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.nl-main.is-editing {
  flex: none;
  padding: 0;
  height: calc(100vh - var(--zg-header-height));
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

/* 移动端抽屉（左侧目录与右侧大纲共用基础样式） */
.nl-drawer-backdrop {
  position: fixed;
  inset: 0;
  z-index: 90;
  background-color: var(--zg-overlay-bg);
  backdrop-filter: blur(4px);
  -webkit-backdrop-filter: blur(4px);
}

.nl-drawer-panel {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 0;
  width: min(304px, 84vw);
  display: flex;
  flex-direction: column;
  background-color: var(--zg-bg-elevated);
  border-right: 1px solid var(--zg-border-default);
  box-shadow: var(--zg-shadow-popover);
}

.nl-drawer-panel.is-right {
  left: auto;
  right: 0;
  border-right: 0;
  border-left: 1px solid var(--zg-border-default);
}

.nl-drawer-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: var(--zg-header-height);
  padding: 0 16px;
  border-bottom: 1px solid var(--zg-border-subtle);
  flex-shrink: 0;
}

.nl-drawer-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 0 6.5px;
  border-radius: 999px;
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-muted);
  font-family: var(--zg-font-mono);
  font-size: 10.5px;
  font-weight: 500;
  font-variant-numeric: tabular-nums;
  line-height: 1.6;
}

.nl-drawer-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--zg-text-muted);
  cursor: pointer;
}

.nl-drawer-close:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.nl-drawer-body {
  flex: 1;
  overflow-y: auto;
  overscroll-behavior: contain;
  padding: 16px 12px 32px;
}

.nl-toc-drawer-body {
  padding: 16px 16px 28px;
}

.nl-drawer-foot {
  padding: 10px 14px calc(10px + env(safe-area-inset-bottom, 0px));
  border-top: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-subtle);
  flex-shrink: 0;
}

.nl-back-top-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 100%;
  height: 34px;
  border-radius: 8px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-secondary);
  font-size: 12.5px;
  font-weight: 520;
  cursor: pointer;
  transition: background-color 140ms var(--zg-ease), border-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease);
}

.nl-back-top-btn:hover {
  background-color: var(--zg-bg-hover);
  border-color: var(--zg-border-strong);
  color: var(--zg-text-primary);
}

/* 左侧目录抽屉淡入淡出 */
.nl-drawer-fade-enter-active,
.nl-drawer-fade-leave-active {
  transition: opacity 180ms var(--zg-ease);
}

.nl-drawer-fade-enter-active .nl-drawer-panel,
.nl-drawer-fade-leave-active .nl-drawer-panel {
  transition: transform 200ms var(--zg-ease);
}

.nl-drawer-fade-enter-from,
.nl-drawer-fade-leave-to {
  opacity: 0;
}

.nl-drawer-fade-enter-from .nl-drawer-panel,
.nl-drawer-fade-leave-to .nl-drawer-panel {
  transform: translateX(-100%);
}

/* 右侧大纲抽屉滑入滑出 */
.nl-toc-drawer-enter-active,
.nl-toc-drawer-leave-active {
  transition: opacity 180ms var(--zg-ease);
}

.nl-toc-drawer-leave-active {
  pointer-events: none;
}

.nl-toc-drawer-enter-active .nl-drawer-panel.is-right,
.nl-toc-drawer-leave-active .nl-drawer-panel.is-right {
  transition: transform 200ms var(--zg-ease);
}

.nl-toc-drawer-enter-from,
.nl-toc-drawer-leave-to {
  opacity: 0;
}

.nl-toc-drawer-enter-from .nl-drawer-panel.is-right,
.nl-toc-drawer-leave-to .nl-drawer-panel.is-right {
  transform: translateX(100%);
}
</style>
