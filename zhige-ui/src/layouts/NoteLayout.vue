<script setup lang="ts">
/**
 * 笔记阅读与原地编辑三栏骨架布局组件。
 * 组织顶部导航栏、桌面端可折叠左侧目录树、中间正文或编辑器主区域、右侧大纲栏以及移动端目录抽屉。
 */
import { ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { PanelLeftClose, PanelLeftOpen, X } from 'lucide-vue-next'
import SearchModal from '@/components/common/SearchModal.vue'
import SiteFooter from '@/components/common/SiteFooter.vue'
import SiteHeader from '@/components/common/SiteHeader.vue'

withDefaults(
  defineProps<{
    editing?: boolean
    hideToc?: boolean
    sidebarCollapsed?: boolean
  }>(),
  {
    editing: false,
    hideToc: false,
    sidebarCollapsed: false,
  },
)

const emit = defineEmits<{
  (e: 'toggle-sidebar'): void
}>()

const route = useRoute()
const searchOpen = ref(false)
const mobileDrawerOpen = ref(false)

watch(
  () => route.fullPath,
  () => {
    mobileDrawerOpen.value = false
  },
)
</script>

<template>
  <div class="min-h-screen flex flex-col bg-canvas text-ink-primary">
    <SiteHeader
      show-sidebar-toggle
      fluid
      @open-search="searchOpen = true"
      @toggle-sidebar="mobileDrawerOpen = !mobileDrawerOpen"
    />

    <!-- 三栏阅读 / 原地编辑骨架 -->
    <div
      class="nl-shell w-full flex-1"
      :class="{
        'is-editing': editing,
        'is-sidebar-collapsed': sidebarCollapsed,
        'is-toc-hidden': hideToc,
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

      <!-- 中栏：正文阅读或原地 CodeMirror 6 编辑器 -->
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

      <!-- 右栏：大纲（阅读态且 xl 宽度以上可见） -->
      <aside v-if="!editing && !hideToc" class="nl-toc hidden xl:block">
        <div class="nl-sticky-rail">
          <slot name="toc" />
        </div>
      </aside>
    </div>

    <!-- 全站极简页脚（编辑态下隐藏，保持沉浸式全屏编辑体验） -->
    <SiteFooter v-if="!editing" fluid />

    <!-- 移动端目录抽屉 -->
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

    <SearchModal v-model:open="searchOpen" />
  </div>
</template>

<style scoped>
.nl-shell {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  width: 100%;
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
  .nl-shell:not(.is-editing):not(.is-toc-hidden) {
    grid-template-columns: var(--zg-sidebar-width) minmax(0, 1fr) var(--zg-toc-width);
  }

  .nl-shell.is-sidebar-collapsed:not(.is-editing):not(.is-toc-hidden) {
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

.nl-main {
  position: relative;
  min-width: 0;
  padding: 28px 20px 72px;
}

@media (min-width: 640px) {
  .nl-main {
    padding: 32px 36px 80px;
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
  top: calc(var(--zg-header-height) + 14px);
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
  padding: 0;
  height: calc(100vh - var(--zg-header-height));
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

/* 移动端抽屉 */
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

.nl-drawer-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: var(--zg-header-height);
  padding: 0 16px;
  border-bottom: 1px solid var(--zg-border-subtle);
  flex-shrink: 0;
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
  padding: 16px 12px 32px;
}

.nl-drawer-fade-enter-active,
.nl-drawer-fade-leave-active {
  transition: opacity 180ms var(--zg-ease);
}

.nl-drawer-fade-enter-from,
.nl-drawer-fade-leave-to {
  opacity: 0;
}
</style>
