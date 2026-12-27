<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { NAlert, NButton, NTabPane, NTabs, NTag, useDialog } from 'naive-ui'
import {
  BookOpen,
  Clock,
  FileText,
  Folder,
  Info,
  Link2,
  RefreshCw,
  RotateCcw,
  Trash2,
} from 'lucide-vue-next'
import WorkspaceLayout from '@/layouts/WorkspaceLayout.vue'
import { ApiError } from '@/api/http'
import { getRecycleBin, purgeRecycleItem, restoreRecycleItem } from '@/api/recycle'
import { DOC_NODE_TYPE_LABELS } from '@/types/doc'
import { BOOK_VISIBILITY_META } from '@/types/kb'
import type { RecycleBinData, RecycleBookItem, RecycleItemType, RecycleNodeItem } from '@/types/recycle'
import { toastError, toastSuccess } from '@/utils/feedback'
import { formatDateTime } from '@/utils/format'

const dialog = useDialog()

const activeTab = ref<'books' | 'nodes'>('books')
const loading = ref(false)
const loadError = ref('')
const operatingKey = ref<string | null>(null)
const data = ref<RecycleBinData>({
  books: [],
  nodes: [],
})

function itemKey(itemType: RecycleItemType, itemId: string): string {
  return `${itemType}:${itemId}`
}

function getRemainingDays(expiresAt: string): number | null {
  if (!expiresAt) return null
  const expireMs = new Date(expiresAt).getTime()
  if (Number.isNaN(expireMs)) return null
  const diff = expireMs - Date.now()
  return Math.max(0, Math.ceil(diff / 86_400_000))
}

function formatExpiryLabel(expiresAt: string): string {
  const days = getRemainingDays(expiresAt)
  if (days === null) return '30 天后清理'
  if (days <= 0) return '即将清理'
  return `剩余 ${days} 天`
}

function isUrgentExpiry(expiresAt: string): boolean {
  const days = getRemainingDays(expiresAt)
  return days !== null && days <= 3
}

async function fetchRecycleBin(): Promise<void> {
  loading.value = true
  loadError.value = ''
  try {
    data.value = await getRecycleBin()
  } catch (error: unknown) {
    loadError.value = error instanceof ApiError ? error.message : '加载回收站失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

async function handleRestoreBook(item: RecycleBookItem): Promise<void> {
  const key = itemKey('BOOK', item.id)
  if (operatingKey.value) return
  operatingKey.value = key
  try {
    await restoreRecycleItem('BOOK', item.id)
    toastSuccess(`已恢复知识库「${item.name}」`)
    await fetchRecycleBin()
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '恢复失败，请稍后重试')
  } finally {
    operatingKey.value = null
  }
}

function confirmPurgeBook(item: RecycleBookItem): void {
  dialog.error({
    title: '彻底删除知识库？',
    content: `确定永久删除知识库「${item.name}」（/${item.slug}）吗？此操作将一并物理清除库内全部目录、文档正文与历史版本，且不可恢复。`,
    positiveText: '彻底删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      const key = itemKey('BOOK', item.id)
      operatingKey.value = key
      try {
        await purgeRecycleItem('BOOK', item.id)
        toastSuccess(`已彻底删除知识库「${item.name}」`)
        await fetchRecycleBin()
      } catch (error: unknown) {
        toastError(error instanceof ApiError ? error.message : '彻底删除失败，请稍后重试')
      } finally {
        operatingKey.value = null
      }
    },
  })
}

async function handleRestoreNode(item: RecycleNodeItem): Promise<void> {
  const key = itemKey('NODE', item.id)
  if (operatingKey.value) return
  operatingKey.value = key
  try {
    await restoreRecycleItem('NODE', item.id)
    toastSuccess(
      item.childCount > 0
        ? `已恢复「${item.title}」及其 ${item.childCount} 个连带子节点`
        : `已恢复「${item.title}」`,
    )
    await fetchRecycleBin()
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '恢复失败，请稍后重试')
  } finally {
    operatingKey.value = null
  }
}

function confirmPurgeNode(item: RecycleNodeItem): void {
  const cascadeTip =
    item.childCount > 0
      ? `同时将永久删除其下 ${item.childCount} 个连带子节点及历史版本，`
      : ''
  dialog.error({
    title: '彻底删除此条目？',
    content: `确定永久删除「${item.title}」吗？${cascadeTip}此操作无法撤销。`,
    positiveText: '彻底删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      const key = itemKey('NODE', item.id)
      operatingKey.value = key
      try {
        await purgeRecycleItem('NODE', item.id)
        toastSuccess(`已彻底删除「${item.title}」`)
        await fetchRecycleBin()
      } catch (error: unknown) {
        toastError(error instanceof ApiError ? error.message : '彻底删除失败，请稍后重试')
      } finally {
        operatingKey.value = null
      }
    },
  })
}

onMounted(() => {
  void fetchRecycleBin()
})
</script>

<template>
  <WorkspaceLayout title="回收站" subtitle="保留 30 天，自动区分主动删除与父级连带删除">
    <template #header-actions>
      <NButton size="small" secondary :loading="loading" @click="fetchRecycleBin">
        <template #icon><RefreshCw :size="13.5" /></template>
        刷新
      </NButton>
    </template>

    <!-- 策略说明条 -->
    <div class="mb-5 flex items-start gap-2.5 rounded-card border border-line bg-subtle/80 px-4 py-3 text-[13px] leading-[1.6] text-ink-secondary">
      <Info :size="16" class="mt-0.5 shrink-0 text-accent-text" />
      <span>
        已删除的知识库与文档/目录将在回收站保留 <strong>30 天</strong>，逾期由后台定时任务自动物理清理。
        此处仅展示主动删除（<code>DIRECT</code>）的条目；恢复知识库不会误恢复此前已单独删除的历史文档，恢复父级节点将一并恢复其连带子节点。
      </span>
    </div>

    <NAlert v-if="loadError" type="error" :show-icon="true" class="mb-5">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <span>{{ loadError }}</span>
        <NButton size="tiny" secondary @click="fetchRecycleBin">重试</NButton>
      </div>
    </NAlert>

    <!-- 首次加载骨架 -->
    <div v-if="loading && data.books.length === 0 && data.nodes.length === 0" class="space-y-3 animate-pulse">
      <div class="h-10 w-60 rounded-control bg-muted/60" />
      <div v-for="idx in 3" :key="idx" class="h-[88px] rounded-card border border-line bg-subtle" />
    </div>

    <!-- 主内容 Tabs -->
    <div v-else class="rounded-card border border-line bg-elevated p-4 shadow-soft sm:p-5">
      <NTabs v-model:value="activeTab" type="line" animated>
        <!-- Tab 1：知识库 -->
        <NTabPane name="books" :tab="`知识库 (${data.books.length})`">
          <div
            v-if="data.books.length === 0"
            class="flex flex-col items-center justify-center rounded-control border border-dashed border-line-strong bg-subtle/50 px-6 py-16 text-center"
          >
            <span class="inline-flex h-11 w-11 items-center justify-center rounded-card bg-muted text-ink-muted">
              <Trash2 :size="20" />
            </span>
            <h2 class="mt-3.5 text-[15px] font-semibold text-ink-primary">没有已删除的知识库</h2>
            <p class="mt-1 text-[13px] text-ink-muted">
              删除的知识库会在此保留 30 天，期间可随时完整恢复。
            </p>
          </div>

          <div v-else class="space-y-3 pt-1">
            <div
              v-for="item in data.books"
              :key="item.id"
              class="flex flex-col gap-4 rounded-control border border-line bg-subtle/40 p-4 transition-colors hover:border-line-strong sm:flex-row sm:items-center sm:justify-between"
            >
              <div class="flex min-w-0 items-start gap-3">
                <span class="mt-0.5 inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-control bg-accent-soft text-accent-text">
                  <BookOpen :size="16" />
                </span>

                <div class="min-w-0">
                  <div class="flex flex-wrap items-center gap-2">
                    <span class="truncate text-[14.5px] font-semibold text-ink-primary">
                      {{ item.name }}
                    </span>
                    <code class="rounded bg-muted px-1.5 py-0.5 font-mono text-[11px] text-ink-muted">
                      /{{ item.slug }}
                    </code>
                    <NTag
                      size="small"
                      :bordered="false"
                      :type="BOOK_VISIBILITY_META[item.visibility].tagType"
                    >
                      {{ BOOK_VISIBILITY_META[item.visibility].label }}
                    </NTag>
                  </div>

                  <p v-if="item.description" class="mt-1 line-clamp-1 text-[12.5px] text-ink-secondary">
                    {{ item.description }}
                  </p>

                  <div class="mt-2 flex flex-wrap items-center gap-3 text-[12px] text-ink-faint">
                    <span class="inline-flex items-center gap-1">
                      <Clock :size="12" />
                      删除于 {{ formatDateTime(item.deletedAt) }}
                    </span>
                    <NTag
                      size="small"
                      :bordered="false"
                      :type="isUrgentExpiry(item.expiresAt) ? 'error' : 'warning'"
                    >
                      {{ formatExpiryLabel(item.expiresAt) }}
                    </NTag>
                  </div>
                </div>
              </div>

              <div class="flex shrink-0 items-center gap-2">
                <NButton
                  size="small"
                  secondary
                  type="primary"
                  :loading="operatingKey === itemKey('BOOK', item.id)"
                  :disabled="operatingKey !== null && operatingKey !== itemKey('BOOK', item.id)"
                  @click="handleRestoreBook(item)"
                >
                  <template #icon><RotateCcw :size="13.5" /></template>
                  恢复
                </NButton>
                <NButton
                  size="small"
                  secondary
                  type="error"
                  :disabled="operatingKey !== null"
                  @click="confirmPurgeBook(item)"
                >
                  <template #icon><Trash2 :size="13.5" /></template>
                  彻底删除
                </NButton>
              </div>
            </div>
          </div>
        </NTabPane>

        <!-- Tab 2：文档与目录 -->
        <NTabPane name="nodes" :tab="`文档与目录 (${data.nodes.length})`">
          <div
            v-if="data.nodes.length === 0"
            class="flex flex-col items-center justify-center rounded-control border border-dashed border-line-strong bg-subtle/50 px-6 py-16 text-center"
          >
            <span class="inline-flex h-11 w-11 items-center justify-center rounded-card bg-muted text-ink-muted">
              <FileText :size="20" />
            </span>
            <h2 class="mt-3.5 text-[15px] font-semibold text-ink-primary">没有已删除的文档或目录</h2>
            <p class="mt-1 text-[13px] text-ink-muted">
              在目录树中删除的文档、分组或外链会在此保留 30 天，恢复时连带子节点将一并还原。
            </p>
          </div>

          <div v-else class="space-y-3 pt-1">
            <div
              v-for="item in data.nodes"
              :key="item.id"
              class="flex flex-col gap-4 rounded-control border border-line bg-subtle/40 p-4 transition-colors hover:border-line-strong sm:flex-row sm:items-center sm:justify-between"
            >
              <div class="flex min-w-0 items-start gap-3">
                <span
                  class="mt-0.5 inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-control"
                  :class="
                    item.nodeType === 'DOC'
                      ? 'bg-accent-soft text-accent-text'
                      : item.nodeType === 'GROUP'
                        ? 'bg-[var(--zg-callout-info-bg)] text-[var(--zg-callout-info-title)]'
                        : 'bg-muted text-ink-secondary'
                  "
                >
                  <FileText v-if="item.nodeType === 'DOC'" :size="16" />
                  <Folder v-else-if="item.nodeType === 'GROUP'" :size="16" />
                  <Link2 v-else :size="16" />
                </span>

                <div class="min-w-0">
                  <div class="flex flex-wrap items-center gap-2">
                    <span class="truncate text-[14.5px] font-semibold text-ink-primary">
                      {{ item.title }}
                    </span>
                    <NTag size="small" :bordered="false" type="default">
                      {{ DOC_NODE_TYPE_LABELS[item.nodeType] || item.nodeType }}
                    </NTag>
                    <NTag
                      v-if="item.childCount > 0"
                      size="small"
                      :bordered="false"
                      type="info"
                    >
                      含 {{ item.childCount }} 个连带子节点
                    </NTag>
                  </div>

                  <div class="mt-1.5 flex flex-wrap items-center gap-2 text-[12px] text-ink-muted">
                    <span class="inline-flex items-center gap-1 rounded bg-muted px-2 py-0.5 text-[11.5px] text-ink-secondary">
                      <BookOpen :size="11.5" />
                      {{ item.bookName }}
                    </span>
                    <code class="font-mono text-[11px] text-ink-faint">/{{ item.slug }}</code>
                  </div>

                  <div class="mt-2 flex flex-wrap items-center gap-3 text-[12px] text-ink-faint">
                    <span class="inline-flex items-center gap-1">
                      <Clock :size="12" />
                      删除于 {{ formatDateTime(item.deletedAt) }}
                    </span>
                    <NTag
                      size="small"
                      :bordered="false"
                      :type="isUrgentExpiry(item.expiresAt) ? 'error' : 'warning'"
                    >
                      {{ formatExpiryLabel(item.expiresAt) }}
                    </NTag>
                    <span v-if="item.childCount > 0" class="text-[11.5px] text-ink-muted">
                      恢复时将连带还原全部子节点
                    </span>
                  </div>
                </div>
              </div>

              <div class="flex shrink-0 items-center gap-2">
                <NButton
                  size="small"
                  secondary
                  type="primary"
                  :title="item.childCount > 0 ? `将与 ${item.childCount} 个连带子节点一起恢复` : '恢复此节点'"
                  :loading="operatingKey === itemKey('NODE', item.id)"
                  :disabled="operatingKey !== null && operatingKey !== itemKey('NODE', item.id)"
                  @click="handleRestoreNode(item)"
                >
                  <template #icon><RotateCcw :size="13.5" /></template>
                  恢复
                </NButton>
                <NButton
                  size="small"
                  secondary
                  type="error"
                  :disabled="operatingKey !== null"
                  @click="confirmPurgeNode(item)"
                >
                  <template #icon><Trash2 :size="13.5" /></template>
                  彻底删除
                </NButton>
              </div>
            </div>
          </div>
        </NTabPane>
      </NTabs>
    </div>
  </WorkspaceLayout>
</template>
