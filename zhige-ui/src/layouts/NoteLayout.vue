<script setup lang="ts">
import { ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { X } from 'lucide-vue-next'
import SearchModal from '@/components/common/SearchModal.vue'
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
      class="nl-shell mx-auto w-full flex-1"
      :class="{
        'is-editing': editing,
        'is-sidebar-collapsed': sidebarCollapsed,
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
        <slot />
      </main>

      <!-- 右栏：大纲（阅读态且 xl 宽度以上可见） -->
      <aside v-if="!editing && !hideToc" class="nl-toc hidden xl:block">
        <div class="nl-sticky-rail">
          <slot name="toc" />
        </div>
      </aside>
    </div>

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
  max-width: 1520px;
}

@media (min-width: 1024px) {
  .nl-shell {
    grid-template-columns: 272px minmax(0, 1fr);
  }

  .nl-shell.is-sidebar-collapsed {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (min-width: 1280px) {
  .nl-shell:not(.is-editing) {
    grid-template-columns: 272px minmax(0, 1fr) 224px;
  }

  .nl-shell.is-sidebar-collapsed:not(.is-editing) {
    grid-template-columns: minmax(0, 1fr) 224px;
  }
}

.nl-sidebar {
  border-right: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-canvas);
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
  padding: 26px 20px 36px 8px;
}

.nl-main {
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
    padding: 34px 52px 88px;
  }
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
