<script setup lang="ts">
/**
 * 亮色 / 深邃暗黑 / 跟随系统三态外观主题切换菜单组件。
 */
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { Check, Monitor, Moon, Sun } from 'lucide-vue-next'
import { useThemeStore, type ThemePreference } from '@/stores/theme'

const themeStore = useThemeStore()
const menuOpen = ref(false)
const rootRef = ref<HTMLElement | null>(null)

/** 主题下拉选项配置。 */
interface ThemeOption {
  value: ThemePreference
  label: string
  hint: string
}

const options: ThemeOption[] = [
  { value: 'light', label: '浅色纸感', hint: '明亮清爽阅读' },
  { value: 'dark', label: '深邃暗黑', hint: '夜间低眩光' },
  { value: 'system', label: '跟随系统', hint: '自动同步外观' },
]

const currentIcon = computed(() => {
  if (themeStore.preference === 'light') return Sun
  if (themeStore.preference === 'dark') return Moon
  return Monitor
})

/**
 * 应用选中的外观主题偏好并关闭菜单。
 *
 * @param value 目标主题模式（light / dark / system）
 */
function selectOption(value: ThemePreference): void {
  themeStore.setPreference(value)
  menuOpen.value = false
}

/**
 * 监听外部点击以收起主题切换菜单。
 *
 * @param event 原生鼠标点击事件
 */
function handleDocumentClick(event: MouseEvent): void {
  if (!menuOpen.value || !rootRef.value) return
  if (!rootRef.value.contains(event.target as Node)) {
    menuOpen.value = false
  }
}

/**
 * 监听键盘事件，按下 Escape 时收起主题切换菜单。
 *
 * @param event 原生键盘事件
 */
function handleKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && menuOpen.value) {
    menuOpen.value = false
  }
}

onMounted(() => {
  document.addEventListener('click', handleDocumentClick)
  document.addEventListener('keydown', handleKeydown)
})

onBeforeUnmount(() => {
  document.removeEventListener('click', handleDocumentClick)
  document.removeEventListener('keydown', handleKeydown)
})
</script>

<template>
  <div ref="rootRef" class="relative inline-flex">
    <button
      type="button"
      class="theme-trigger"
      :aria-expanded="menuOpen"
      aria-label="切换主题模式"
      title="切换外观主题"
      @click="menuOpen = !menuOpen"
    >
      <component :is="currentIcon" :size="16" :stroke-width="1.85" />
    </button>

    <Transition name="theme-pop">
      <div v-if="menuOpen" class="theme-menu" role="menu">
        <button
          v-for="item in options"
          :key="item.value"
          type="button"
          role="menuitemradio"
          :aria-checked="themeStore.preference === item.value"
          class="theme-item"
          :class="{ 'is-active': themeStore.preference === item.value }"
          @click="selectOption(item.value)"
        >
          <span class="theme-item-icon">
            <Sun v-if="item.value === 'light'" :size="14" :stroke-width="1.9" />
            <Moon v-else-if="item.value === 'dark'" :size="14" :stroke-width="1.9" />
            <Monitor v-else :size="14" :stroke-width="1.9" />
          </span>
          <span class="theme-item-copy">
            <span class="theme-item-label">{{ item.label }}</span>
            <span class="theme-item-hint">{{ item.hint }}</span>
          </span>
          <Check
            v-if="themeStore.preference === item.value"
            :size="14"
            :stroke-width="2.2"
            class="theme-item-check"
          />
        </button>
      </div>
    </Transition>
  </div>
</template>

<style scoped>
.theme-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: var(--zg-radius-md);
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-secondary);
  cursor: pointer;
  box-shadow: var(--zg-specular-top);
  transition:
    background-color 140ms var(--zg-ease),
    border-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease),
    box-shadow 140ms var(--zg-ease),
    transform 140ms var(--zg-ease);
}

.theme-trigger:hover {
  background-color: var(--zg-bg-elevated);
  border-color: var(--zg-border-strong);
  color: var(--zg-text-primary);
  box-shadow: var(--zg-shadow-soft), var(--zg-specular-top);
  transform: translateY(-0.5px);
}

.theme-trigger:focus-visible {
  outline: 2px solid var(--zg-accent-border);
  outline-offset: 1px;
}

.theme-menu {
  position: absolute;
  top: calc(100% + 8px);
  right: 0;
  z-index: 60;
  width: 184px;
  padding: 5px;
  border-radius: var(--zg-radius-lg);
  background-color: var(--zg-bg-elevated);
  border: 1px solid var(--zg-border-default);
  box-shadow: var(--zg-shadow-popover);
}

.theme-item {
  display: flex;
  align-items: center;
  gap: 9px;
  width: 100%;
  padding: 7px 9px;
  border-radius: var(--zg-radius-md);
  background: transparent;
  color: var(--zg-text-secondary);
  text-align: left;
  cursor: pointer;
  transition: background-color 120ms var(--zg-ease), color 120ms var(--zg-ease);
}

.theme-item:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.theme-item.is-active {
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.theme-item-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 6px;
  background-color: var(--zg-bg-muted);
  color: inherit;
  flex-shrink: 0;
}

.theme-item.is-active .theme-item-icon {
  background-color: var(--zg-accent-soft-hover);
}

.theme-item-copy {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
}

.theme-item-label {
  font-size: 13px;
  font-weight: 550;
  line-height: 1.25;
}

.theme-item-hint {
  font-size: 11px;
  color: var(--zg-text-faint);
  line-height: 1.3;
  margin-top: 1px;
}

.theme-item-check {
  color: var(--zg-accent);
  flex-shrink: 0;
}

.theme-pop-enter-active,
.theme-pop-leave-active {
  transition: opacity 140ms var(--zg-ease), transform 140ms var(--zg-ease);
  transform-origin: top right;
}

.theme-pop-enter-from,
.theme-pop-leave-to {
  opacity: 0;
  transform: translateY(-4px) scale(0.97);
}
</style>
