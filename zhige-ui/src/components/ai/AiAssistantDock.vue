<script setup lang="ts">
/**
 * 门户端 AI 工作台全局宿主组件。
 * 挂载于 App.vue 顶层，保证首页 `/` 与阅读页 `/notes/:slug` 之间跳转时流式对话不中断；
 * 统一接管全局快捷键（Ctrl/Cmd + I 切换右侧停靠分栏）、克制的右下角收起态快捷入口及双态工作台面板。
 */
import { computed, onBeforeUnmount, onMounted, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Sparkles } from 'lucide-vue-next'
import AiAssistantDrawer from '@/components/ai/AiAssistantDrawer.vue'
import { useAiStore } from '@/stores/ai'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const aiStore = useAiStore()
const authStore = useAuthStore()

/** 允许启用 AI 助手的门户路由名称集合 */
const ALLOWED_ROUTE_NAMES = new Set(['home', 'notes-index', 'note-detail'])

/** 当前路由是否属于门户阅读端 */
const isPortalRoute = computed(() => {
  const name = typeof route.name === 'string' ? route.name : ''
  return ALLOWED_ROUTE_NAMES.has(name)
})

/** 是否满足挂载门户 AI 工作台的全部条件 */
const showDock = computed(
  () =>
    authStore.isAuthenticated &&
    !authStore.mustChangeCredentials &&
    isPortalRoute.value &&
    aiStore.meta.enabled &&
    !aiStore.editorActive,
)

/**
 * 判断当前键盘焦点是否处于可编辑输入元素内，避免快捷键与文本编辑冲突。
 *
 * @param target 键盘事件目标节点
 * @returns 位于输入框、文本域或富文本可编辑区域时返回 true
 */
function isEditableTarget(target: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement)) return false
  const tag = target.tagName
  if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') return true
  if (target.isContentEditable) return true
  return Boolean(target.closest('[contenteditable="true"], .cm-editor, .ProseMirror'))
}

/**
 * 监听全局快捷键：按下 Ctrl+I / Cmd+I 快速展开或收起右侧并排停靠 AI 分栏。
 *
 * @param event 原生键盘事件
 */
function handleGlobalShortcut(event: KeyboardEvent): void {
  if (!showDock.value) return
  if (!(event.ctrlKey || event.metaKey) || event.altKey || event.shiftKey) return
  if (event.key.toLowerCase() !== 'i') return
  if (isEditableTarget(event.target)) return
  event.preventDefault()
  aiStore.toggleDrawer()
}

watch(
  () => authStore.isAuthenticated,
  (authenticated) => {
    if (authenticated) {
      void aiStore.fetchMeta(true)
    } else {
      aiStore.resetAll()
    }
  },
)

watch(
  () => route.name,
  (name) => {
    const routeName = typeof name === 'string' ? name : ''
    if (!ALLOWED_ROUTE_NAMES.has(routeName)) {
      if (aiStore.viewMode !== 'closed') {
        aiStore.setViewMode('closed')
      }
      return
    }
    if (routeName === 'home') {
      aiStore.setCurrentDoc(null)
      aiStore.setEditorActive(false)
    }
  },
)

onMounted(() => {
  document.addEventListener('keydown', handleGlobalShortcut)
  if (authStore.isAuthenticated) {
    void aiStore.fetchMeta()
  }
})

onBeforeUnmount(() => {
  document.removeEventListener('keydown', handleGlobalShortcut)
})
</script>

<template>
  <template v-if="showDock">
    <!-- 收起态下保留克制的右下角轻胶囊入口；展开停靠或双栏聚焦时自动隐藏避免遮挡 -->
    <Teleport to="body">
      <Transition name="ai-trigger-fade">
        <div v-if="aiStore.viewMode === 'closed'" class="ai-trigger-wrap">
          <button
            type="button"
            class="ai-trigger-pill"
            aria-label="打开知阁 AI 并排分栏 (Ctrl+I)"
            title="打开知阁 AI 分栏 (Ctrl+I)"
            @click="aiStore.setViewMode('docked')"
          >
            <Sparkles :size="15" :stroke-width="1.95" class="ai-trigger-icon" />
            <span class="ai-trigger-label">问 AI</span>
            <kbd class="ai-trigger-kbd hidden sm:inline-flex">Ctrl I</kbd>
          </button>
        </div>
      </Transition>
    </Teleport>

    <AiAssistantDrawer />
  </template>
</template>

<style scoped>
.ai-trigger-wrap {
  position: fixed;
  right: 22px;
  bottom: 22px;
  z-index: 68;
}

.ai-trigger-pill {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  height: 38px;
  padding: 0 13px;
  border-radius: 999px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-primary);
  font-size: 12.5px;
  font-weight: 560;
  cursor: pointer;
  box-shadow: var(--zg-shadow-card), var(--zg-specular-top);
  transition:
    border-color 150ms var(--zg-ease),
    background-color 150ms var(--zg-ease),
    box-shadow 150ms var(--zg-ease),
    transform 150ms var(--zg-ease);
}

.ai-trigger-pill:hover {
  border-color: var(--zg-accent-border);
  box-shadow: var(--zg-shadow-card-hover), var(--zg-specular-top);
  transform: translateY(-1px);
}

.ai-trigger-icon {
  color: var(--zg-accent-text);
  flex-shrink: 0;
}

.ai-trigger-label {
  white-space: nowrap;
}

.ai-trigger-kbd {
  align-items: center;
  height: 18px;
  padding: 0 5px;
  border-radius: 4px;
  border: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-faint);
  font-family: var(--zg-font-mono);
  font-size: 10px;
  font-weight: 500;
  line-height: 1;
}

.ai-trigger-fade-enter-active,
.ai-trigger-fade-leave-active {
  transition: opacity 150ms var(--zg-ease), transform 150ms var(--zg-ease);
}

.ai-trigger-fade-enter-from,
.ai-trigger-fade-leave-to {
  opacity: 0;
  transform: translateY(6px) scale(0.96);
}

@media (max-width: 639px) {
  .ai-trigger-wrap {
    right: 16px;
    bottom: calc(16px + env(safe-area-inset-bottom, 0px));
  }

  .ai-trigger-pill {
    height: 36px;
    padding: 0 12px;
  }
}
</style>
