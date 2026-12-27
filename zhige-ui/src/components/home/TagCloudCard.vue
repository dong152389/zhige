<script setup lang="ts">
/**
 * 首页右侧高频标签词云卡片组件。
 * 基于 Apache ECharts 5 与 echarts-wordcloud 按需异步渲染交互式彩色词云图，
 * 支持亮暗双主题配色、悬停提示、点击筛选标签与容器尺寸自适应重绘。
 */
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { Tag, X } from 'lucide-vue-next'
import type { ECElementEvent, EChartsCoreOption, EChartsType } from 'echarts/core'
import { useThemeStore } from '@/stores/theme'
import type { TaxonomyCount } from '@/types/site'
import { getHueStyle, resolveWordCloudColor } from '@/utils/palette'
import { isTaxonomyEqual } from '@/utils/taxonomy'

/** 词云文本样式结构（严格类型，避免使用 any）。 */
interface WordCloudTextStyleOption {
  /** 文本填充颜色 */
  color?: string
  /** 字体粗细 */
  fontWeight?: number | string
  /** 字体族 */
  fontFamily?: string
  /** 文本阴影模糊半径 */
  textShadowBlur?: number
  /** 文本阴影颜色 */
  textShadowColor?: string
}

/** 词云单个数据项结构。 */
interface WordCloudDatum {
  /** 标签名称 */
  name: string
  /** 标签关联文章频次 */
  value: number
  /** 常态与筛选态文本样式 */
  textStyle: WordCloudTextStyleOption
  /** 悬停高亮态文本样式 */
  emphasis: {
    focus: 'none'
    textStyle: WordCloudTextStyleOption
  }
}

/** 动态加载后的 ECharts 核心模块类型。 */
type EChartsCoreModule = typeof import('echarts/core')

/** 词云画布统一字体族，与站点全局 Tokens 保持一致。 */
const CLOUD_FONT_FAMILY =
  '"Inter", "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei UI", "Microsoft YaHei", -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif'

/** 容器尺寸变化防抖延时（毫秒）。 */
const RESIZE_DEBOUNCE_MS = 120

/** 未选中标签在存在激活筛选条件时的透明度。 */
const DIMMED_OPACITY = 0.35

/** 骨架屏条状占位配置，模拟词云视觉层次。 */
const SKELETON_ROWS: readonly (readonly number[])[] = [
  [52, 86, 60],
  [68, 108, 48],
  [44, 76, 82, 38],
  [92, 62, 54],
  [56, 74, 46],
]

/** 模块级缓存的 ECharts 加载 Promise，避免路由往返时重复动态导入。 */
let echartsLoaderPromise: Promise<EChartsCoreModule> | null = null

const props = withDefaults(
  defineProps<{
    tags: TaxonomyCount[]
    activeTag: string
    loading?: boolean
  }>(),
  {
    loading: false,
  },
)

const emit = defineEmits<{
  (e: 'select', tag: string): void
}>()

const themeStore = useThemeStore()
const chartContainerRef = ref<HTMLDivElement | null>(null)

let chartInstance: EChartsType | null = null
let resizeObserver: ResizeObserver | null = null
let resizeTimer: number | null = null
let isDisposed = false
let hasRenderedOnce = false
let observedElement: HTMLDivElement | null = null

/** 按频次降序、名称字典序稳定排列后的标签列表，保证布局结果确定一致。 */
const sortedTags = computed<TaxonomyCount[]>(() =>
  [...props.tags].sort((a, b) => {
    if (b.count !== a.count) return b.count - a.count
    return a.name.localeCompare(b.name, 'zh-CN')
  }),
)

/** 词云容器的无障碍说明文案。 */
const chartAriaLabel = computed<string>(() => {
  if (props.activeTag) {
    return `高频标签词云图，共 ${props.tags.length} 个标签，当前已筛选标签 ${props.activeTag}`
  }
  return `高频标签词云图，共 ${props.tags.length} 个标签，点击任意标签可筛选文章`
})

/**
 * 按需异步加载 ECharts 核心模块、Tooltip 提示组件及词云扩展（内置 Canvas 渲染器）。
 *
 * @returns 已完成组件注册的 ECharts 核心模块 Promise
 */
function loadECharts(): Promise<EChartsCoreModule> {
  if (!echartsLoaderPromise) {
    echartsLoaderPromise = Promise.all([
      import('echarts/core'),
      import('echarts/lib/component/tooltip'),
      import('echarts-wordcloud'),
    ])
      .then(([echartsCore]) => echartsCore)
      .catch((error: unknown) => {
        echartsLoaderPromise = null
        throw error
      })
  }
  return echartsLoaderPromise
}

/**
 * 将六位十六进制颜色转换为带透明度的 RGBA 字符串。
 *
 * @param hex 十六进制颜色字符串（如 `#2563EB`）
 * @param alpha 透明度（0~1）
 * @returns RGBA 颜色字符串
 */
function hexToRgba(hex: string, alpha: number): string {
  const cleaned = hex.replace('#', '')
  if (cleaned.length !== 6) return hex
  const r = Number.parseInt(cleaned.slice(0, 2), 16)
  const g = Number.parseInt(cleaned.slice(2, 4), 16)
  const b = Number.parseInt(cleaned.slice(4, 6), 16)
  return `rgba(${r}, ${g}, ${b}, ${alpha})`
}

/**
 * 根据标签数量动态计算词云字号区间，使少量标签与大量标签均保持均衡观感。
 *
 * @param tagCount 当前标签总数
 * @returns 最小字号与最大字号二元组 `[min, max]`
 */
function resolveSizeRange(tagCount: number): [number, number] {
  if (tagCount <= 6) return [16, 30]
  if (tagCount <= 12) return [14, 34]
  return [13, 38]
}

/**
 * 构造传递给 ECharts 词云系列的完整配置对象。
 *
 * @param animate 是否启用布局入场动画
 * @returns ECharts 核心配置对象
 */
function buildChartOption(animate: boolean): EChartsCoreOption {
  const isDark = themeStore.isDark
  const hasActiveFilter = props.activeTag.trim().length > 0
  const items = sortedTags.value

  const data: WordCloudDatum[] = items.map((item) => {
    const baseColor = resolveWordCloudColor(item.name, isDark)
    const isActive = isTaxonomyEqual(item.name, props.activeTag)
    const isDimmed = hasActiveFilter && !isActive

    const normalStyle: WordCloudTextStyleOption = {
      color: isDimmed ? hexToRgba(baseColor, DIMMED_OPACITY) : baseColor,
      fontWeight: isActive ? 700 : 600,
      ...(isActive
        ? {
            textShadowBlur: 8,
            textShadowColor: hexToRgba(baseColor, isDark ? 0.55 : 0.28),
          }
        : {}),
    }

    return {
      name: item.name,
      value: item.count,
      textStyle: normalStyle,
      emphasis: {
        focus: 'none',
        textStyle: {
          color: baseColor,
          fontWeight: 700,
          textShadowBlur: 6,
          textShadowColor: hexToRgba(baseColor, isDark ? 0.55 : 0.3),
        },
      },
    }
  })

  return {
    tooltip: {
      trigger: 'item',
      renderMode: 'richText',
      confine: true,
      backgroundColor: isDark ? 'rgba(17, 24, 39, 0.94)' : 'rgba(255, 255, 255, 0.96)',
      borderColor: isDark ? 'rgba(255, 255, 255, 0.14)' : 'rgba(15, 23, 42, 0.12)',
      borderWidth: 1,
      padding: [6, 10],
      textStyle: {
        color: isDark ? '#E2E8F0' : '#0F172A',
        fontSize: 12,
        fontFamily: CLOUD_FONT_FAMILY,
      },
      /**
       * 生成纯文本悬停提示，避免任何 HTML 注入风险。
       *
       * @param params ECharts 提示框回调参数
       * @returns 格式化后的纯文本提示内容
       */
      formatter: (params: unknown): string => {
        if (!params || typeof params !== 'object') return ''
        const record = params as { name?: unknown; value?: unknown }
        const name = typeof record.name === 'string' ? record.name : ''
        const value = typeof record.value === 'number' ? record.value : 0
        if (!name) return ''
        return `#${name} · ${value} 篇笔记`
      },
    },
    series: [
      {
        type: 'wordCloud',
        shape: 'square',
        left: 'center',
        top: 'center',
        width: '96%',
        height: '96%',
        sizeRange: resolveSizeRange(items.length),
        rotationRange: [-90, 90],
        rotationStep: 45,
        gridSize: 6,
        drawOutOfBound: false,
        shrinkToFit: true,
        layoutAnimation: animate,
        cursor: 'pointer',
        textStyle: {
          fontFamily: CLOUD_FONT_FAMILY,
          fontWeight: 600,
        },
        emphasis: {
          focus: 'none',
          textStyle: {
            fontWeight: 700,
          },
        },
        data,
      },
    ],
  }
}

/**
 * 响应词云单词点击事件，切换对应标签筛选状态。
 *
 * @param params ECharts 点击事件对象
 */
function handleChartClick(params: ECElementEvent): void {
  const clickedName = typeof params.name === 'string' ? params.name.trim() : ''
  if (!clickedName) return
  const isActive = isTaxonomyEqual(clickedName, props.activeTag)
  emit('select', isActive ? '' : clickedName)
}

/**
 * 清除容器尺寸监听防抖定时器。
 */
function clearResizeTimer(): void {
  if (resizeTimer !== null) {
    window.clearTimeout(resizeTimer)
    resizeTimer = null
  }
}

/**
 * 销毁当前 ECharts 实例并重置关联状态。
 */
function disposeChart(): void {
  clearResizeTimer()
  if (chartInstance) {
    chartInstance.off('click', handleChartClick)
    chartInstance.dispose()
    chartInstance = null
  }
  hasRenderedOnce = false
}

/**
 * 解除对旧容器元素的 ResizeObserver 监听。
 */
function disconnectResizeObserver(): void {
  clearResizeTimer()
  if (resizeObserver) {
    resizeObserver.disconnect()
    resizeObserver = null
  }
  observedElement = null
}

/**
 * 为词云容器绑定防抖 ResizeObserver，容器宽度变更时自适应调整画布尺寸。
 *
 * @param el 词云容器 DOM 元素
 */
function ensureResizeObserver(el: HTMLDivElement): void {
  if (typeof ResizeObserver === 'undefined') return
  if (observedElement === el && resizeObserver) return

  disconnectResizeObserver()
  observedElement = el
  resizeObserver = new ResizeObserver((entries) => {
    const entry = entries[0]
    if (!entry || isDisposed) return
    const { width, height } = entry.contentRect
    if (width <= 0 || height <= 0) return

    clearResizeTimer()
    resizeTimer = window.setTimeout(() => {
      resizeTimer = null
      if (isDisposed || !chartContainerRef.value) return
      if (chartInstance) {
        chartInstance.resize()
      } else if (props.tags.length > 0) {
        void renderWordCloud(false)
      }
    }, RESIZE_DEBOUNCE_MS)
  })
  resizeObserver.observe(el)
}

/**
 * 初始化或更新 ECharts 词云图渲染。
 *
 * @param allowAnimation 是否允许本次更新播放布局动画
 * @returns 异步渲染任务 Promise
 */
async function renderWordCloud(allowAnimation: boolean): Promise<void> {
  if (isDisposed) return
  await nextTick()
  if (isDisposed) return

  const el = chartContainerRef.value
  if (!el || props.tags.length === 0) {
    disconnectResizeObserver()
    disposeChart()
    return
  }

  ensureResizeObserver(el)

  // 容器暂未获得有效尺寸时等待 ResizeObserver 回调后再初始化
  if (el.clientWidth <= 0 || el.clientHeight <= 0) {
    return
  }

  try {
    const echartsCore = await loadECharts()
    if (isDisposed || chartContainerRef.value !== el) return

    if (!chartInstance) {
      chartInstance = echartsCore.init(el, undefined, { renderer: 'canvas' })
      chartInstance.on('click', handleChartClick)
    }

    const animate = allowAnimation && !hasRenderedOnce
    chartInstance.setOption(buildChartOption(animate), { notMerge: true })
    hasRenderedOnce = true
  } catch (error: unknown) {
    console.error('词云图初始化或渲染失败：', error)
  }
}

watch(
  sortedTags,
  () => {
    hasRenderedOnce = false
    void renderWordCloud(true)
  },
  { immediate: true },
)

watch(
  [() => props.activeTag, () => themeStore.isDark],
  () => {
    if (props.tags.length === 0) return
    void renderWordCloud(false)
  },
)

watch(chartContainerRef, (el) => {
  if (!el) {
    disconnectResizeObserver()
    disposeChart()
  }
})

onBeforeUnmount(() => {
  isDisposed = true
  disconnectResizeObserver()
  disposeChart()
})
</script>

<template>
  <section class="tc-card" aria-label="高频标签">
    <header class="tc-header">
      <div class="flex min-w-0 items-center gap-2">
        <Tag :size="14" :stroke-width="2" class="shrink-0 text-accent-text" />
        <h2 class="shrink-0 text-[13.5px] font-semibold tracking-[-0.015em] text-ink-primary">
          高频标签
        </h2>
      </div>

      <div class="flex min-w-0 shrink-0 items-center gap-1.5">
        <button
          v-if="activeTag"
          type="button"
          class="tc-active-chip"
          :style="getHueStyle(activeTag)"
          :title="`清除标签筛选：#${activeTag}`"
          @click="emit('select', '')"
        >
          <span class="truncate">#{{ activeTag }}</span>
          <X :size="11" class="shrink-0" />
        </button>
        <span
          v-if="tags.length > 0"
          class="zg-tabular shrink-0 rounded-full bg-muted px-2 py-0.5 font-mono text-[11px] font-medium text-ink-muted"
        >
          {{ tags.length }}
        </span>
      </div>
    </header>

    <div class="tc-body">
      <!-- 首次加载骨架 -->
      <div v-if="loading && tags.length === 0" class="tc-skeleton" aria-hidden="true">
        <div v-for="(row, rowIdx) in SKELETON_ROWS" :key="rowIdx" class="tc-skeleton-row">
          <span
            v-for="(width, itemIdx) in row"
            :key="`${rowIdx}-${itemIdx}`"
            class="tc-skeleton-bar animate-pulse"
            :style="{
              width: `${width}px`,
              height: `${rowIdx === 1 || rowIdx === 2 ? 20 : 14}px`,
            }"
          />
        </div>
      </div>

      <!-- 交互式词云画布 -->
      <div
        v-else-if="tags.length > 0"
        ref="chartContainerRef"
        class="tc-canvas"
        role="img"
        :aria-label="chartAriaLabel"
      />

      <!-- 空状态 -->
      <div v-else class="tc-empty">
        <Tag :size="18" class="text-ink-faint opacity-75" />
        <span>暂无标签</span>
      </div>
    </div>

    <footer v-if="tags.length > 0" class="tc-footer">
      点击词云中的任意标签筛选文章
    </footer>
  </section>
</template>

<style scoped>
.tc-card {
  border-radius: 16px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-card), var(--zg-specular-top);
  overflow: hidden;
  transition: var(--zg-theme-transition);
}

.tc-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 14px 16px 6px;
}

.tc-active-chip {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  max-width: 132px;
  height: 22px;
  padding: 0 7px 0 8px;
  border-radius: 999px;
  border: 1px solid var(--zg-item-border, var(--zg-accent-border));
  background-color: var(--zg-item-bg, var(--zg-accent-soft));
  color: var(--zg-item-text, var(--zg-accent-text));
  font-size: 11px;
  font-weight: 560;
  cursor: pointer;
  transition:
    background-color 140ms var(--zg-ease),
    border-color 140ms var(--zg-ease);
}

.tc-active-chip:hover {
  border-color: var(--zg-item-solid, var(--zg-accent));
  background-color: var(--zg-item-bg-hover, var(--zg-accent-soft-hover));
}

.tc-active-chip:focus-visible {
  outline: 2px solid var(--zg-item-solid, var(--zg-accent));
  outline-offset: 2px;
}

.tc-body {
  padding: 4px 10px 6px;
}

.tc-canvas {
  width: 100%;
  height: 272px;
}

.tc-skeleton {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 14px;
  height: 272px;
  padding: 12px;
}

.tc-skeleton-row {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
}

.tc-skeleton-bar {
  display: block;
  border-radius: 6px;
  background-color: var(--zg-bg-muted);
}

.tc-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  height: 168px;
  padding: 18px 8px;
  font-size: 12.5px;
  color: var(--zg-text-faint);
}

.tc-footer {
  padding: 8px 16px 12px;
  border-top: 1px solid var(--zg-border-subtle);
  text-align: center;
  font-size: 11.5px;
  line-height: 1.4;
  color: var(--zg-text-faint);
  user-select: none;
}
</style>
