<script setup lang="ts">
/**
 * 管理后台「知识库索引」标签页组件。
 * 展示 PostgreSQL 向量库连接状态、文档索引覆盖率、总分块数及 Embedding 模型维度，
 * 支持一键全量重建索引以及按关键词/状态筛选的分页文档索引管理与单篇重建。
 */
import { computed, h, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import {
  NButton,
  NDataTable,
  NInput,
  NPagination,
  NPopconfirm,
  NSelect,
  NTag,
  type DataTableColumns,
} from 'naive-ui'
import {
  AlertTriangle,
  CheckCircle2,
  Database,
  FileText,
  Layers,
  RefreshCw,
  Search,
  Sparkles,
  XCircle,
} from 'lucide-vue-next'
import { getAiIndexSummary, listAiIndexDocs, rebuildAllAiIndex, reindexAiDoc } from '@/api/ai'
import { ApiError } from '@/api/http'
import type { AiDocIndexStatus, AiIndexSummary } from '@/types/ai'
import { toastError, toastSuccess } from '@/utils/feedback'
import { formatDateTime } from '@/utils/format'

const summary = ref<AiIndexSummary | null>(null)
const summaryLoading = ref(false)
const rebuildingAll = ref(false)

const docs = ref<AiDocIndexStatus[]>([])
const docsLoading = ref(false)
const total = ref(0)
const page = ref(1)
const pageSize = ref(20)
const statusFilter = ref<string>('')
const keyword = ref('')
const reindexingDocId = ref<string | null>(null)
let rebuildPollTimer: number | null = null

/**
 * 停止后台索引重建轮询定时器。
 */
function stopRebuildPolling(): void {
  if (rebuildPollTimer !== null) {
    window.clearTimeout(rebuildPollTimer)
    rebuildPollTimer = null
  }
}

/**
 * 当后端正在执行全量重建或自动存量补齐时，每 3 秒静默轮询刷新进度直到完成。
 */
function scheduleRebuildPollingIfNeeded(): void {
  stopRebuildPolling()
  if (!summary.value?.rebuilding) return
  rebuildPollTimer = window.setTimeout(() => {
    rebuildPollTimer = null
    void refreshAll()
  }, 3000)
}

const statusOptions = [
  { label: '全部状态', value: '' },
  { label: '已索引', value: 'INDEXED' },
  { label: '待索引', value: 'PENDING' },
  { label: '索引中', value: 'INDEXING' },
  { label: '需重建', value: 'STALE' },
  { label: '未索引', value: 'UNINDEXED' },
  { label: '失败', value: 'FAILED' },
]

/** 是否需要提示管理员触发全量重建索引 */
const needsRebuildHint = computed(() => {
  const s = summary.value
  if (!s || !s.pgVectorReady) return false
  if (s.dimensionMismatch) return true
  if (s.failedDocs > 0 || s.pendingDocs > 0 || (s.staleDocs ?? 0) > 0) return true
  return s.totalPublishedDocs > 0 && s.indexedDocs < s.totalPublishedDocs
})

/**
 * 将索引状态枚举映射为中文文案与 Naive UI 标签配色。
 *
 * @param status 原始状态值
 * @returns 标签展示文本与语义类型
 */
function resolveStatusBadge(status: string): {
  label: string
  type: 'success' | 'warning' | 'error' | 'info' | 'default'
} {
  switch (status.toUpperCase()) {
    case 'INDEXED':
      return { label: '已索引', type: 'success' }
    case 'INDEXING':
      return { label: '索引中', type: 'info' }
    case 'PENDING':
      return { label: '待索引', type: 'warning' }
    case 'STALE':
      return { label: '待更新', type: 'warning' }
    case 'FAILED':
      return { label: '失败', type: 'error' }
    default:
      return { label: '未索引', type: 'default' }
  }
}

/** 表格列定义 */
const columns = computed<DataTableColumns<AiDocIndexStatus>>(() => [
  {
    title: '文章标题',
    key: 'docTitle',
    minWidth: 220,
    ellipsis: { tooltip: true },
    render: (row) =>
      h(
        RouterLink,
        {
          to: `/notes/${encodeURIComponent(row.docSlug)}`,
          class: 'font-medium text-ink-primary hover:text-accent-text hover:underline',
        },
        { default: () => row.docTitle },
      ),
  },
  {
    title: '状态',
    key: 'status',
    width: 100,
    render: (row) => {
      const badge = resolveStatusBadge(row.status)
      return h(
        NTag,
        { size: 'small', type: badge.type, bordered: false },
        { default: () => badge.label },
      )
    },
  },
  {
    title: '分块数',
    key: 'chunkCount',
    width: 90,
    align: 'right',
    render: (row) =>
      h('span', { class: 'zg-tabular font-mono text-[12.5px]' }, String(row.chunkCount ?? 0)),
  },
  {
    title: '模型 / 维度',
    key: 'embeddingModelName',
    minWidth: 160,
    ellipsis: { tooltip: true },
    render: (row) => {
      const model = row.embeddingModelName || '—'
      const dim = row.embeddingDimensions ? ` (${row.embeddingDimensions}d)` : ''
      return h('span', { class: 'font-mono text-[12px] text-ink-secondary' }, `${model}${dim}`)
    },
  },
  {
    title: '最近索引时间',
    key: 'lastIndexedAt',
    width: 156,
    render: (row) =>
      h(
        'span',
        { class: 'zg-tabular font-mono text-[12px] text-ink-muted' },
        formatDateTime(row.lastIndexedAt),
      ),
  },
  {
    title: '失败原因',
    key: 'errorMessage',
    minWidth: 180,
    ellipsis: { tooltip: true },
    render: (row) =>
      row.errorMessage
        ? h('span', { class: 'text-[12px] text-[var(--zg-callout-danger-title)]' }, row.errorMessage)
        : h('span', { class: 'text-ink-faint' }, '—'),
  },
  {
    title: '操作',
    key: 'actions',
    width: 112,
    fixed: 'right',
    render: (row) =>
      h(
        NButton,
        {
          size: 'tiny',
          secondary: true,
          type: 'primary',
          loading: reindexingDocId.value === row.docId,
          disabled: !summary.value?.pgVectorReady,
          onClick: () => void handleReindexDoc(row),
        },
        { default: () => '重新索引' },
      ),
  },
])

/**
 * 拉取向量索引汇总统计。
 */
async function fetchSummary(): Promise<void> {
  summaryLoading.value = true
  try {
    summary.value = await getAiIndexSummary()
    scheduleRebuildPollingIfNeeded()
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '加载索引汇总信息失败')
  } finally {
    summaryLoading.value = false
  }
}

/**
 * 分页查询文档索引状态列表。
 */
async function fetchDocs(): Promise<void> {
  docsLoading.value = true
  try {
    const res = await listAiIndexDocs({
      page: page.value,
      size: pageSize.value,
      status: statusFilter.value,
      keyword: keyword.value,
    })
    docs.value = res.records ?? []
    total.value = res.total ?? 0
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '加载文档索引列表失败')
  } finally {
    docsLoading.value = false
  }
}

/**
 * 同时刷新统计概览与当前页文档列表。
 */
async function refreshAll(): Promise<void> {
  await Promise.all([fetchSummary(), fetchDocs()])
}

/**
 * 执行搜索（重置至第 1 页）。
 */
function handleSearch(): void {
  page.value = 1
  void fetchDocs()
}

/**
 * 切换页码并加载对应分页数据。
 *
 * @param nextPage 目标页码
 */
function handlePageChange(nextPage: number): void {
  page.value = nextPage
  void fetchDocs()
}

/**
 * 对单篇文章触发重新向量化索引。
 *
 * @param row 目标文档索引行数据
 */
async function handleReindexDoc(row: AiDocIndexStatus): Promise<void> {
  reindexingDocId.value = row.docId
  try {
    await reindexAiDoc(row.docId)
    toastSuccess(`已提交「${row.docTitle}」重新索引`)
    await refreshAll()
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '触发单篇重建索引失败')
  } finally {
    reindexingDocId.value = null
  }
}

/**
 * 触发全站已发布文档全量重建向量索引。
 */
async function handleRebuildAll(): Promise<void> {
  rebuildingAll.value = true
  try {
    await rebuildAllAiIndex()
    toastSuccess('全量索引重建任务已触发，稍后可刷新查看最新进度')
    await refreshAll()
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '触发全量重建索引失败')
  } finally {
    rebuildingAll.value = false
  }
}

watch(statusFilter, () => {
  page.value = 1
  void fetchDocs()
})

onMounted(() => {
  void refreshAll()
})

onBeforeUnmount(() => {
  stopRebuildPolling()
})
</script>

<template>
  <div class="space-y-5">
    <!-- 顶部 4 张核心统计指标卡 -->
    <div class="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-4">
      <div class="ai-stat-card">
        <div class="flex items-center justify-between text-[12px] text-ink-muted">
          <span>PostgreSQL 向量库</span>
          <Database :size="15" class="text-accent-text" />
        </div>
        <div class="mt-2.5 flex items-center gap-2">
          <template v-if="summary?.pgVectorReady">
            <CheckCircle2 :size="18" class="text-[var(--zg-status-ok)]" />
            <span class="text-[18px] font-bold text-ink-primary">已连接</span>
          </template>
          <template v-else>
            <XCircle :size="18" class="text-[var(--zg-status-err)]" />
            <span class="text-[18px] font-bold text-ink-primary">未就绪</span>
          </template>
        </div>
        <div class="mt-1 truncate text-[11.5px] text-ink-faint">
          {{ summary?.pgVectorMessage || (summary?.pgVectorReady ? 'pgvector 扩展运行正常' : '请检查向量库连接配置') }}
        </div>
      </div>

      <div class="ai-stat-card">
        <div class="flex items-center justify-between text-[12px] text-ink-muted">
          <span>已索引 / 总发布文档</span>
          <FileText :size="15" class="text-accent-text" />
        </div>
        <div class="zg-tabular mt-2.5 text-[22px] font-bold tracking-tight text-ink-primary">
          {{ summary?.indexedDocs ?? 0 }}
          <span class="text-[14px] font-medium text-ink-faint">/ {{ summary?.totalPublishedDocs ?? 0 }}</span>
        </div>
        <div class="mt-1 text-[11.5px] text-ink-faint">
          待处理 {{ summary?.pendingDocs ?? 0 }} · 失败 {{ summary?.failedDocs ?? 0 }}
        </div>
      </div>

      <div class="ai-stat-card">
        <div class="flex items-center justify-between text-[12px] text-ink-muted">
          <span>知识库总分块数</span>
          <Layers :size="15" class="text-accent-text" />
        </div>
        <div class="zg-tabular mt-2.5 text-[22px] font-bold tracking-tight text-ink-primary">
          {{ (summary?.totalChunks ?? 0).toLocaleString('zh-CN') }}
        </div>
        <div class="mt-1 truncate text-[11.5px] text-ink-faint">
          最近索引：{{ formatDateTime(summary?.lastIndexedAt) }}
        </div>
      </div>

      <div class="ai-stat-card">
        <div class="flex items-center justify-between text-[12px] text-ink-muted">
          <span>当前 Embedding 模型</span>
          <Sparkles :size="15" class="text-accent-text" />
        </div>
        <div class="mt-2.5 truncate text-[16px] font-bold text-ink-primary" :title="summary?.embeddingModelName || undefined">
          {{ summary?.embeddingModelName || '未配置' }}
        </div>
        <div class="mt-1 font-mono text-[11.5px] text-ink-faint">
          维度：{{ summary?.embeddingDimensions ?? '—' }}
          <template v-if="summary?.dimensionMismatch">
            （存量 {{ summary?.indexedDimensions ?? '未知' }}）
          </template>
        </div>
      </div>
    </div>

    <!-- 正在后台构建索引进度横幅 -->
    <div
      v-if="summary?.rebuilding"
      class="flex flex-wrap items-center justify-between gap-3 rounded-card border border-[var(--zg-callout-info-border)] bg-[var(--zg-callout-info-bg)] px-4 py-3 text-[13px] text-[var(--zg-callout-info-title)]"
    >
      <div class="flex items-center gap-2.5">
        <RefreshCw :size="15" class="shrink-0 animate-spin" />
        <span>
          正在后台异步构建知识库向量索引（已索引 {{ summary.indexedDocs }} / {{ summary.totalPublishedDocs }} 篇，共 {{ (summary.totalChunks ?? 0).toLocaleString('zh-CN') }} 分块），页面将自动刷新进度…
        </span>
      </div>
    </div>

    <!-- 维度变化 / 未索引告警与一键全量重建横幅 -->
    <div
      v-else-if="needsRebuildHint"
      class="flex flex-wrap items-center justify-between gap-3 rounded-card border border-[var(--zg-callout-warning-border)] bg-[var(--zg-callout-warning-bg)] px-4 py-3"
    >
      <div class="flex min-w-0 items-center gap-2.5 text-[13px] text-[var(--zg-callout-warning-title)]">
        <AlertTriangle :size="16" class="shrink-0" />
        <span>
          <template v-if="summary?.dimensionMismatch">
            检测到当前 Embedding 模型维度与存量向量不一致，建议执行「一键全量重建索引」。
          </template>
          <template v-else>
            存在未索引、待更新或失败的已发布文档，建议执行「一键全量重建索引」以保持检索完整。
          </template>
        </span>
      </div>
      <NPopconfirm
        positive-text="立即重建"
        negative-text="取消"
        @positive-click="handleRebuildAll"
      >
        <template #trigger>
          <NButton size="small" type="warning" secondary :loading="rebuildingAll">
            <template #icon><RefreshCw :size="13.5" /></template>
            一键全量重建索引
          </NButton>
        </template>
        确定对全部已发布文档重建向量索引吗？重建期间将消耗一定 Embedding Token。
      </NPopconfirm>
    </div>

    <!-- 工具条 + 文档索引表格 -->
    <section class="rounded-card border border-line bg-elevated p-4 sm:p-5">
      <div class="mb-4 flex flex-wrap items-center justify-between gap-3">
        <div class="flex flex-wrap items-center gap-2">
          <NInput
            v-model:value="keyword"
            size="small"
            clearable
            placeholder="搜索文章标题或 Slug…"
            style="width: 240px"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          >
            <template #prefix>
              <Search :size="13.5" class="text-ink-faint" />
            </template>
          </NInput>
          <NSelect
            v-model:value="statusFilter"
            size="small"
            :options="statusOptions"
            style="width: 132px"
          />
          <NButton size="small" secondary @click="handleSearch">查询</NButton>
        </div>

        <div class="flex items-center gap-2">
          <NButton size="small" secondary :loading="summaryLoading || docsLoading" @click="refreshAll">
            <template #icon><RefreshCw :size="13.5" /></template>
            刷新状态
          </NButton>
          <NPopconfirm
            positive-text="开始重建"
            negative-text="取消"
            @positive-click="handleRebuildAll"
          >
            <template #trigger>
              <NButton
                size="small"
                type="primary"
                secondary
                :loading="rebuildingAll"
                :disabled="!summary?.pgVectorReady"
              >
                一键全量重建索引
              </NButton>
            </template>
            确定立即重建全部已发布文档的向量索引吗？
          </NPopconfirm>
        </div>
      </div>

      <NDataTable
        :columns="columns"
        :data="docs"
        :loading="docsLoading"
        :row-key="(row: AiDocIndexStatus) => row.docId"
        :scroll-x="880"
        size="small"
      />

      <div v-if="total > pageSize" class="mt-4 flex justify-end">
        <NPagination
          :page="page"
          :item-count="total"
          :page-size="pageSize"
          @update:page="handlePageChange"
        />
      </div>
    </section>
  </div>
</template>

<style scoped>
.ai-stat-card {
  border-radius: 12px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  padding: 16px;
  box-shadow: var(--zg-shadow-soft);
}
</style>
