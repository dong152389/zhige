<script setup lang="ts">
/**
 * 管理后台「用量统计」标签页组件。
 * 展示今日/近7日/近30日 Token 消耗与调用次数概览卡片，
 * 使用 ECharts 绘制自适应亮/暗双主题的每日 Token 趋势图，并提供按模型与按场景聚合统计表。
 */
import { computed, h, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { NButton, NDataTable, NRadioButton, NRadioGroup, NSpin, type DataTableColumns } from 'naive-ui'
import { Activity, BarChart3, Calendar, Cpu, RefreshCw, Zap } from 'lucide-vue-next'
import * as echarts from 'echarts/core'
import { BarChart, LineChart } from 'echarts/charts'
import { GridComponent, LegendComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { getAiUsageSummary } from '@/api/ai'
import { ApiError } from '@/api/http'
import { useThemeStore } from '@/stores/theme'
import {
  AI_SCENE_LABELS,
  type AiModelUsageItem,
  type AiSceneUsageItem,
  type AiUsageSummary,
} from '@/types/ai'
import { toastError } from '@/utils/feedback'

echarts.use([BarChart, LineChart, GridComponent, TooltipComponent, LegendComponent, CanvasRenderer])

const themeStore = useThemeStore()

const days = ref<number>(30)
const loading = ref(false)
const usage = ref<AiUsageSummary | null>(null)
const chartRef = ref<HTMLElement | null>(null)

let chartInstance: echarts.ECharts | null = null
let resizeObserver: ResizeObserver | null = null

/** 按模型聚合表格列定义 */
const modelColumns: DataTableColumns<AiModelUsageItem> = [
  {
    title: '模型名称',
    key: 'modelName',
    minWidth: 160,
    ellipsis: { tooltip: true },
    render: (row) => h('span', { class: 'font-mono text-[12.5px] font-medium text-ink-primary' }, row.modelName || '未知'),
  },
  {
    title: '类型',
    key: 'modelType',
    width: 100,
    render: (row) => h('span', { class: 'text-[12px] text-ink-muted' }, String(row.modelType || '—')),
  },
  {
    title: '调用次数',
    key: 'requestCount',
    width: 96,
    align: 'right',
    render: (row) => h('span', { class: 'zg-tabular font-mono text-[12.5px]' }, (row.requestCount ?? 0).toLocaleString('zh-CN')),
  },
  {
    title: '输入 Token',
    key: 'promptTokens',
    width: 112,
    align: 'right',
    render: (row) => h('span', { class: 'zg-tabular font-mono text-[12px] text-ink-secondary' }, (row.promptTokens ?? 0).toLocaleString('zh-CN')),
  },
  {
    title: '输出 Token',
    key: 'completionTokens',
    width: 112,
    align: 'right',
    render: (row) => h('span', { class: 'zg-tabular font-mono text-[12px] text-ink-secondary' }, (row.completionTokens ?? 0).toLocaleString('zh-CN')),
  },
  {
    title: '总 Token',
    key: 'totalTokens',
    width: 116,
    align: 'right',
    render: (row) => h('span', { class: 'zg-tabular font-mono text-[12.5px] font-semibold text-accent-text' }, (row.totalTokens ?? 0).toLocaleString('zh-CN')),
  },
]

/** 按场景聚合表格列定义 */
const sceneColumns: DataTableColumns<AiSceneUsageItem> = [
  {
    title: '业务场景',
    key: 'scene',
    minWidth: 140,
    render: (row) =>
      h(
        'span',
        { class: 'font-medium text-ink-primary' },
        row.sceneLabel || AI_SCENE_LABELS[row.scene.toUpperCase()] || row.scene,
      ),
  },
  {
    title: '调用次数',
    key: 'requestCount',
    width: 96,
    align: 'right',
    render: (row) => h('span', { class: 'zg-tabular font-mono text-[12.5px]' }, (row.requestCount ?? 0).toLocaleString('zh-CN')),
  },
  {
    title: '输入 Token',
    key: 'promptTokens',
    width: 112,
    align: 'right',
    render: (row) => h('span', { class: 'zg-tabular font-mono text-[12px] text-ink-secondary' }, (row.promptTokens ?? 0).toLocaleString('zh-CN')),
  },
  {
    title: '输出 Token',
    key: 'completionTokens',
    width: 112,
    align: 'right',
    render: (row) => h('span', { class: 'zg-tabular font-mono text-[12px] text-ink-secondary' }, (row.completionTokens ?? 0).toLocaleString('zh-CN')),
  },
  {
    title: '总 Token',
    key: 'totalTokens',
    width: 116,
    align: 'right',
    render: (row) => h('span', { class: 'zg-tabular font-mono text-[12.5px] font-semibold text-accent-text' }, (row.totalTokens ?? 0).toLocaleString('zh-CN')),
  },
]

/** 每日趋势是否有非空数据 */
const hasTrendData = computed(() => (usage.value?.dailyTrend?.length ?? 0) > 0)

/**
 * 格式化 Token 数值，超过十万时保持简洁可读。
 *
 * @param val 原始 Token 计数
 * @returns 带千分位分隔的数字文案
 */
function formatNum(val?: number | null): string {
  return Number(val ?? 0).toLocaleString('zh-CN')
}

/**
 * 从当前主题 CSS 变量中读取图表配色，确保亮/暗主题 100% 一致。
 *
 * @returns ECharts 配色集合
 */
function resolveChartPalette(): {
  accent: string
  promptColor: string
  completionColor: string
  textColor: string
  mutedColor: string
  splitLineColor: string
  tooltipBg: string
  tooltipBorder: string
} {
  const isDark = themeStore.isDark
  return {
    accent: isDark ? '#2dd4bf' : '#0d9488',
    promptColor: isDark ? '#60a5fa' : '#2563eb',
    completionColor: isDark ? '#2dd4bf' : '#0d9488',
    textColor: isDark ? '#cbd5e1' : '#334155',
    mutedColor: isDark ? '#7c8aa5' : '#64748b',
    splitLineColor: isDark ? 'rgba(255,255,255,0.06)' : 'rgba(15,23,42,0.06)',
    tooltipBg: isDark ? '#111827' : '#ffffff',
    tooltipBorder: isDark ? 'rgba(255,255,255,0.12)' : 'rgba(15,23,42,0.1)',
  }
}

/**
 * 初始化或刷新 ECharts 每日 Token 消耗趋势图。
 */
function renderChart(): void {
  const el = chartRef.value
  if (!el) return
  if (!chartInstance) {
    chartInstance = echarts.init(el)
  }

  const trend = usage.value?.dailyTrend ?? []
  const palette = resolveChartPalette()
  const dates = trend.map((item) => item.date.slice(5))
  const promptSeries = trend.map((item) => item.promptTokens ?? 0)
  const completionSeries = trend.map((item) => item.completionTokens ?? 0)
  const requestSeries = trend.map((item) => item.requestCount ?? 0)

  chartInstance.setOption({
    animationDuration: 320,
    tooltip: {
      trigger: 'axis',
      backgroundColor: palette.tooltipBg,
      borderColor: palette.tooltipBorder,
      borderWidth: 1,
      textStyle: {
        color: palette.textColor,
        fontSize: 12,
      },
      axisPointer: {
        type: 'shadow',
      },
    },
    legend: {
      top: 0,
      right: 4,
      itemWidth: 10,
      itemHeight: 10,
      textStyle: {
        color: palette.mutedColor,
        fontSize: 11.5,
      },
    },
    grid: {
      top: 34,
      right: 44,
      bottom: 28,
      left: 52,
    },
    xAxis: {
      type: 'category',
      data: dates,
      axisLine: { lineStyle: { color: palette.splitLineColor } },
      axisTick: { show: false },
      axisLabel: { color: palette.mutedColor, fontSize: 11 },
    },
    yAxis: [
      {
        type: 'value',
        name: 'Token',
        nameTextStyle: { color: palette.mutedColor, fontSize: 11 },
        splitLine: { lineStyle: { color: palette.splitLineColor } },
        axisLabel: { color: palette.mutedColor, fontSize: 11 },
      },
      {
        type: 'value',
        name: '次数',
        nameTextStyle: { color: palette.mutedColor, fontSize: 11 },
        splitLine: { show: false },
        axisLabel: { color: palette.mutedColor, fontSize: 11 },
      },
    ],
    series: [
      {
        name: '输入 Token',
        type: 'bar',
        stack: 'tokens',
        barMaxWidth: 20,
        itemStyle: { color: palette.promptColor, borderRadius: [0, 0, 2, 2] },
        data: promptSeries,
      },
      {
        name: '输出 Token',
        type: 'bar',
        stack: 'tokens',
        barMaxWidth: 20,
        itemStyle: { color: palette.completionColor, borderRadius: [4, 4, 0, 0] },
        data: completionSeries,
      },
      {
        name: '调用次数',
        type: 'line',
        yAxisIndex: 1,
        smooth: true,
        symbolSize: 5,
        lineStyle: { width: 2, color: palette.accent },
        itemStyle: { color: palette.accent },
        data: requestSeries,
      },
    ],
  })
}

/**
 * 拉取指定统计周期内的 AI 用量汇总并重绘趋势图。
 */
async function fetchUsage(): Promise<void> {
  loading.value = true
  try {
    usage.value = await getAiUsageSummary(days.value)
    await nextTick()
    renderChart()
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '加载 AI 用量统计失败')
  } finally {
    loading.value = false
  }
}

watch(days, () => {
  void fetchUsage()
})

watch(
  () => themeStore.isDark,
  () => {
    void nextTick(() => renderChart())
  },
)

onMounted(() => {
  void fetchUsage()
  if (typeof ResizeObserver !== 'undefined') {
    resizeObserver = new ResizeObserver(() => {
      chartInstance?.resize()
    })
    if (chartRef.value) {
      resizeObserver.observe(chartRef.value)
    }
  }
})

watch(chartRef, (el, prevEl) => {
  if (prevEl && resizeObserver) {
    resizeObserver.unobserve(prevEl)
  }
  if (el && resizeObserver) {
    resizeObserver.observe(el)
    void nextTick(() => renderChart())
  }
})

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  resizeObserver = null
  chartInstance?.dispose()
  chartInstance = null
})
</script>

<template>
  <div class="space-y-5">
    <!-- 顶部周期筛选与刷新 -->
    <div class="flex flex-wrap items-center justify-between gap-3">
      <NRadioGroup v-model:value="days" size="small">
        <NRadioButton :value="7">近 7 天</NRadioButton>
        <NRadioButton :value="30">近 30 天</NRadioButton>
        <NRadioButton :value="90">近 90 天</NRadioButton>
      </NRadioGroup>

      <NButton size="small" secondary :loading="loading" @click="fetchUsage">
        <template #icon><RefreshCw :size="13.5" /></template>
        刷新统计
      </NButton>
    </div>

    <NSpin :show="loading">
      <div class="space-y-5">
        <!-- 概览卡片 -->
        <div class="grid grid-cols-1 gap-3 sm:grid-cols-3">
          <div class="ai-usage-card">
            <div class="flex items-center justify-between text-[12px] text-ink-muted">
              <span>今日消耗</span>
              <Zap :size="15" class="text-accent-text" />
            </div>
            <div class="zg-tabular mt-2.5 text-[24px] font-bold tracking-tight text-ink-primary">
              {{ formatNum(usage?.todayTokens) }}
              <span class="text-[12px] font-normal text-ink-faint">tokens</span>
            </div>
            <div class="mt-1 text-[12px] text-ink-muted">
              共 {{ formatNum(usage?.todayRequests) }} 次调用
            </div>
          </div>

          <div class="ai-usage-card">
            <div class="flex items-center justify-between text-[12px] text-ink-muted">
              <span>近 7 日消耗</span>
              <Calendar :size="15" class="text-accent-text" />
            </div>
            <div class="zg-tabular mt-2.5 text-[24px] font-bold tracking-tight text-ink-primary">
              {{ formatNum(usage?.last7dTokens) }}
              <span class="text-[12px] font-normal text-ink-faint">tokens</span>
            </div>
            <div class="mt-1 text-[12px] text-ink-muted">
              共 {{ formatNum(usage?.last7dRequests) }} 次调用
            </div>
          </div>

          <div class="ai-usage-card">
            <div class="flex items-center justify-between text-[12px] text-ink-muted">
              <span>近 30 日消耗</span>
              <Activity :size="15" class="text-accent-text" />
            </div>
            <div class="zg-tabular mt-2.5 text-[24px] font-bold tracking-tight text-ink-primary">
              {{ formatNum(usage?.last30dTokens) }}
              <span class="text-[12px] font-normal text-ink-faint">tokens</span>
            </div>
            <div class="mt-1 text-[12px] text-ink-muted">
              共 {{ formatNum(usage?.last30dRequests) }} 次调用
            </div>
          </div>
        </div>

        <!-- ECharts 每日趋势图 -->
        <section class="rounded-card border border-line bg-elevated p-5">
          <div class="mb-4 flex items-center gap-2">
            <BarChart3 :size="16" class="text-accent-text" />
            <h3 class="text-[14.5px] font-semibold text-ink-primary">
              近 {{ days }} 天每日 Token 消耗与调用趋势
            </h3>
          </div>

          <div v-show="hasTrendData" ref="chartRef" class="h-[300px] w-full" />
          <div
            v-if="!hasTrendData && !loading"
            class="flex h-[240px] flex-col items-center justify-center text-[13px] text-ink-muted"
          >
            <BarChart3 :size="24" class="mb-2 text-ink-faint" />
            当前统计周期内暂无 AI 调用数据
          </div>
        </section>

        <!-- 按模型与按场景聚合表 -->
        <div class="grid grid-cols-1 gap-4 xl:grid-cols-2">
          <section class="rounded-card border border-line bg-elevated p-4 sm:p-5">
            <div class="mb-3 flex items-center gap-2">
              <Cpu :size="15" class="text-accent-text" />
              <h3 class="text-[14px] font-semibold text-ink-primary">按模型聚合</h3>
            </div>
            <NDataTable
              :columns="modelColumns"
              :data="usage?.byModel ?? []"
              :row-key="(row: AiModelUsageItem) => `${row.modelConfigId ?? 'x'}-${row.modelName}`"
              :scroll-x="620"
              size="small"
            />
          </section>

          <section class="rounded-card border border-line bg-elevated p-4 sm:p-5">
            <div class="mb-3 flex items-center gap-2">
              <Activity :size="15" class="text-accent-text" />
              <h3 class="text-[14px] font-semibold text-ink-primary">按场景聚合</h3>
            </div>
            <NDataTable
              :columns="sceneColumns"
              :data="usage?.byScene ?? []"
              :row-key="(row: AiSceneUsageItem) => row.scene"
              :scroll-x="540"
              size="small"
            />
          </section>
        </div>
      </div>
    </NSpin>
  </div>
</template>

<style scoped>
.ai-usage-card {
  border-radius: 12px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  padding: 16px;
  box-shadow: var(--zg-shadow-soft);
}
</style>
