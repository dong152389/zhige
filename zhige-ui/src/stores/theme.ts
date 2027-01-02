import { computed, ref, watchEffect } from 'vue'
import { defineStore } from 'pinia'
import { darkTheme, type GlobalTheme, type GlobalThemeOverrides } from 'naive-ui'

/** 主题偏好模式：亮色、暗色或跟随系统 */
export type ThemePreference = 'light' | 'dark' | 'system'

/** 本地持久化主题偏好的 storage 键名 */
const STORAGE_KEY = 'zhige-theme'

/**
 * 从本地存储读取用户保存的主题偏好。
 *
 * @returns 已保存的主题模式；无效或不可读取时默认返回 `'system'`
 */
function readStoredPreference(): ThemePreference {
  try {
    const value = localStorage.getItem(STORAGE_KEY)
    if (value === 'light' || value === 'dark' || value === 'system') {
      return value
    }
  } catch {
    // 忽略无痕模式或存储受限异常
  }
  return 'system'
}

/**
 * 全局主题状态 Store，负责亮/暗/跟随系统模式切换、DOM 类名同步及 Naive UI 主题变量覆写。
 */
export const useThemeStore = defineStore('theme', () => {
  const preference = ref<ThemePreference>(readStoredPreference())
  const systemMedia =
    typeof window !== 'undefined' && typeof window.matchMedia === 'function'
      ? window.matchMedia('(prefers-color-scheme: dark)')
      : null
  const systemPrefersDark = ref<boolean>(systemMedia?.matches ?? false)

  if (systemMedia) {
    /**
     * 响应系统配色方案变更事件。
     *
     * @param event 媒体查询变更事件对象
     */
    const onChange = (event: MediaQueryListEvent) => {
      systemPrefersDark.value = event.matches
    }
    systemMedia.addEventListener('change', onChange)
  }

  const resolvedTheme = computed<'light' | 'dark'>(() => {
    if (preference.value === 'system') {
      return systemPrefersDark.value ? 'dark' : 'light'
    }
    return preference.value
  })

  const isDark = computed<boolean>(() => resolvedTheme.value === 'dark')

  watchEffect(() => {
    if (typeof document === 'undefined') return
    document.documentElement.classList.toggle('dark', isDark.value)
    document.documentElement.style.colorScheme = resolvedTheme.value
  })

  /**
   * 设置并持久化新的主题偏好。
   *
   * @param next 目标主题模式
   */
  function setPreference(next: ThemePreference): void {
    preference.value = next
    try {
      localStorage.setItem(STORAGE_KEY, next)
    } catch {
      // 忽略写入异常
    }
  }

  /** 按 `light -> dark -> system` 顺序循环切换主题偏好 */
  function cycleTheme(): void {
    const order: ThemePreference[] = ['light', 'dark', 'system']
    const nextIndex = (order.indexOf(preference.value) + 1) % order.length
    setPreference(order[nextIndex] ?? 'system')
  }

  const naiveTheme = computed<GlobalTheme | null>(() => (isDark.value ? darkTheme : null))

  const naiveThemeOverrides = computed<GlobalThemeOverrides>(() => {
    if (isDark.value) {
      return {
        common: {
          primaryColor: '#2DD4BF',
          primaryColorHover: '#5EEAD4',
          primaryColorPressed: '#14B8A6',
          primaryColorSuppl: '#2DD4BF',
          infoColor: '#60A5FA',
          successColor: '#34D399',
          warningColor: '#FBBF24',
          errorColor: '#FB7185',
          bodyColor: '#0B0F17',
          cardColor: '#121826',
          modalColor: '#121826',
          popoverColor: '#141B2B',
          tableColor: '#0F141F',
          inputColor: '#0F141F',
          borderColor: 'rgba(255, 255, 255, 0.08)',
          dividerColor: 'rgba(255, 255, 255, 0.07)',
          textColorBase: '#E2E8F0',
          textColor1: '#E2E8F0',
          textColor2: '#94A3B8',
          textColor3: '#7C8AA5',
          borderRadius: '8px',
          borderRadiusSmall: '6px',
          fontFamily:
            '"Inter", "PingFang SC", "Microsoft YaHei UI", "Microsoft YaHei", -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif',
          fontFamilyMono:
            '"JetBrains Mono", "Fira Code", ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace',
        },
        Card: {
          borderRadius: '12px',
          color: '#121826',
          borderColor: 'rgba(255, 255, 255, 0.08)',
        },
        Button: {
          borderRadiusMedium: '8px',
          borderRadiusSmall: '6px',
          textColorPrimary: '#042F2E',
          textColorHoverPrimary: '#042F2E',
          textColorPressedPrimary: '#042F2E',
          textColorFocusPrimary: '#042F2E',
          fontWeightStrong: '600',
        },
        Input: {
          borderRadius: '8px',
          color: '#0F141F',
          colorFocus: '#0F141F',
          border: '1px solid rgba(255, 255, 255, 0.1)',
          borderHover: '1px solid rgba(45, 212, 191, 0.45)',
          borderFocus: '1px solid #2DD4BF',
        },
        Tag: {
          borderRadius: '999px',
        },
        Tooltip: {
          color: '#1E293B',
          textColor: '#F1F5F9',
          borderRadius: '8px',
        },
      }
    }

    return {
      common: {
        primaryColor: '#0D9488',
        primaryColorHover: '#0F766E',
        primaryColorPressed: '#115E59',
        primaryColorSuppl: '#0D9488',
        infoColor: '#2563EB',
        successColor: '#059669',
        warningColor: '#D97706',
        errorColor: '#DC2626',
        bodyColor: '#FFFFFF',
        cardColor: '#FFFFFF',
        modalColor: '#FFFFFF',
        popoverColor: '#FFFFFF',
        tableColor: '#FFFFFF',
        inputColor: '#FFFFFF',
        borderColor: 'rgba(15, 23, 42, 0.08)',
        dividerColor: 'rgba(15, 23, 42, 0.07)',
        textColorBase: '#0F172A',
        textColor1: '#0F172A',
        textColor2: '#475569',
        textColor3: '#64748B',
        borderRadius: '8px',
        borderRadiusSmall: '6px',
        fontFamily:
          '"Inter", "PingFang SC", "Microsoft YaHei UI", "Microsoft YaHei", -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif',
        fontFamilyMono:
          '"JetBrains Mono", "Fira Code", ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace',
      },
      Card: {
        borderRadius: '12px',
        color: '#FFFFFF',
        borderColor: 'rgba(15, 23, 42, 0.08)',
      },
      Button: {
        borderRadiusMedium: '8px',
        borderRadiusSmall: '6px',
        fontWeightStrong: '600',
      },
      Input: {
        borderRadius: '8px',
        color: '#FFFFFF',
        colorFocus: '#FFFFFF',
        border: '1px solid rgba(15, 23, 42, 0.1)',
        borderHover: '1px solid rgba(13, 148, 136, 0.48)',
        borderFocus: '1px solid #0D9488',
      },
      Tag: {
        borderRadius: '999px',
      },
      Tooltip: {
        color: '#1E293B',
        textColor: '#F8FAFC',
        borderRadius: '8px',
      },
    }
  })

  return {
    preference,
    resolvedTheme,
    isDark,
    naiveTheme,
    naiveThemeOverrides,
    setPreference,
    cycleTheme,
  }
})
