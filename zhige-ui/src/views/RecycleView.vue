<script setup lang="ts">
/**
 * 站长回收站管理视图组件。
 * 仅展示主动删除（DIRECT）的条目及其同批次连带子节点数量，支持 30 天内恢复与二次确认永久物理删除。
 */
import { onMounted, ref } from 'vue'
import { NButton, NEmpty, NSpin, useDialog } from 'naive-ui'
import {
  ArrowLeft,
  Clock,
  ExternalLink,
  FileText,
  Folder,
  Lock,
  RotateCcw,
  Trash2,
} from 'lucide-vue-next'
import { ApiError } from '@/api/http'
import {
  getRecycleBin,
  purgeRecycleNode,
  restoreRecycleNode,
} from '@/api/recycle'
import SiteLayout from '@/layouts/SiteLayout.vue'
import { NOTE_NODE_TYPE_LABELS } from '@/types/note'
import type { RecycleNodeItem } from '@/types/recycle'
import { toastError, toastSuccess } from '@/utils/feedback'
import { formatDateTime, getRemainingDays } from '@/utils/format'

const dialog = useDialog()
const loading = ref(false)
const errorMessage = ref('')
const items = ref<RecycleNodeItem[]>([])
const busyId = ref<string | null>(null)

/**
 * 加载回收站内所有主动删除的条目列表。
 *
 * @returns 异步加载完成后的 Promise
 */
async function loadItems(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    items.value = await getRecycleBin()
  } catch (error: unknown) {
    errorMessage.value = error instanceof ApiError ? error.message : '加载回收站失败'
  } finally {
    loading.value = false
  }
}

/**
 * 恢复指定回收站条目（仅还原同批次连带删除的子节点）并刷新列表。
 *
 * @param item 待恢复的回收站条目
 * @returns 异步恢复完成后的 Promise
 */
async function handleRestore(item: RecycleNodeItem): Promise<void> {
  if (busyId.value) return
  busyId.value = item.id
  try {
    await restoreRecycleNode(item.id)
    toastSuccess(`已恢复「${item.title}」`)
    await loadItems()
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '恢复失败，请稍后重试')
  } finally {
    busyId.value = null
  }
}

/**
 * 弹出高危确认框，永久物理删除指定回收站节点及其连带子节点与历史快照。
 *
 * @param item 待彻底删除的回收站条目
 */
function confirmPurge(item: RecycleNodeItem): void {
  dialog.error({
    title: `彻底删除「${item.title}」？`,
    content:
      item.childCount > 0
        ? `该操作不可撤销，将永久物理删除该节点及其同批次连带删除的 ${item.childCount} 个子节点，包括历史版本快照。`
        : '该操作不可撤销，将永久物理删除该节点及其历史版本快照。',
    positiveText: '确认彻底删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      busyId.value = item.id
      try {
        await purgeRecycleNode(item.id)
        toastSuccess(`已彻底删除「${item.title}」`)
        await loadItems()
      } catch (error: unknown) {
        toastError(error instanceof ApiError ? error.message : '彻底删除失败')
      } finally {
        busyId.value = null
      }
    },
  })
}

onMounted(() => {
  void loadItems()
})
</script>

<template>
  <SiteLayout>
    <div class="mx-auto max-w-[920px] px-4 py-10 sm:px-6 sm:py-12">
      <!-- 顶部返回与标题 -->
      <div class="mb-8 flex flex-wrap items-end justify-between gap-4">
        <div>
          <RouterLink
            to="/notes"
            class="mb-3 inline-flex items-center gap-1.5 text-[12.5px] font-medium text-ink-muted transition-colors hover:text-ink-primary"
          >
            <ArrowLeft :size="13.5" />
            返回笔记目录
          </RouterLink>
          <h1 class="text-[22px] font-bold tracking-tight text-ink-primary">回收站</h1>
          <p class="mt-1 text-[13.5px] text-ink-muted">
            仅展示主动删除的条目；恢复时仅还原同批次连带删除的子节点，30 天到期自动清理。
          </p>
        </div>

        <span v-if="!loading && items.length > 0" class="rounded-full bg-muted px-3 py-1 font-mono text-[12px] text-ink-muted">
          共 {{ items.length }} 项
        </span>
      </div>

      <div v-if="loading && items.length === 0" class="flex justify-center py-24">
        <NSpin description="正在加载回收站…" />
      </div>

      <div
        v-else-if="errorMessage"
        class="rounded-card border border-[var(--zg-callout-danger-border)] bg-[var(--zg-callout-danger-bg)] px-6 py-10 text-center"
      >
        <p class="text-[13.5px] text-[var(--zg-callout-danger-title)]">{{ errorMessage }}</p>
        <NButton size="small" secondary class="mt-4" @click="loadItems">重新加载</NButton>
      </div>

      <div
        v-else-if="items.length === 0"
        class="rounded-card border border-dashed border-line-strong bg-subtle/40 py-20"
      >
        <NEmpty description="回收站空空如也" />
      </div>

      <div v-else class="divide-y divide-line-subtle overflow-hidden rounded-card border border-line bg-elevated">
        <div
          v-for="item in items"
          :key="item.id"
          class="flex flex-col gap-4 px-5 py-4 transition-colors hover:bg-subtle/60 sm:flex-row sm:items-center sm:justify-between"
        >
          <div class="flex min-w-0 items-start gap-3">
            <span class="mt-0.5 inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-muted text-ink-secondary">
              <Folder v-if="item.nodeType === 'GROUP'" :size="15" />
              <ExternalLink v-else-if="item.nodeType === 'LINK'" :size="14" />
              <FileText v-else :size="15" />
            </span>

            <div class="min-w-0">
              <div class="flex flex-wrap items-center gap-2">
                <span class="truncate text-[14.5px] font-semibold text-ink-primary">
                  {{ item.title }}
                </span>
                <span class="rounded bg-muted px-1.5 py-0.5 text-[10.5px] font-medium text-ink-muted">
                  {{ NOTE_NODE_TYPE_LABELS[item.nodeType] }}
                </span>
                <span
                  v-if="item.visibility === 'PRIVATE'"
                  class="inline-flex items-center gap-0.5 rounded-full border border-[var(--zg-callout-warning-border)] bg-[var(--zg-callout-warning-bg)] px-1.5 py-0.5 text-[10.5px] font-medium text-[var(--zg-callout-warning-title)]"
                >
                  <Lock :size="9.5" />
                  私密
                </span>
                <span
                  v-if="item.childCount > 0"
                  class="rounded-full bg-accent-soft px-2 py-0.5 text-[10.5px] font-medium text-accent-text"
                >
                  含 {{ item.childCount }} 个连带子节点
                </span>
              </div>

              <div class="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 text-[12px] text-ink-faint">
                <span>删除于 {{ formatDateTime(item.deletedAt) }}</span>
                <span class="inline-flex items-center gap-1">
                  <Clock :size="11.5" />
                  剩余 {{ getRemainingDays(item.expiresAt) }} 天
                </span>
              </div>
            </div>
          </div>

          <div class="flex shrink-0 items-center gap-2 sm:pl-4">
            <NButton
              size="small"
              secondary
              :loading="busyId === item.id"
              :disabled="busyId !== null && busyId !== item.id"
              @click="handleRestore(item)"
            >
              <template #icon><RotateCcw :size="13.5" /></template>
              恢复
            </NButton>
            <NButton
              size="small"
              quaternary
              type="error"
              :disabled="busyId !== null"
              @click="confirmPurge(item)"
            >
              <template #icon><Trash2 :size="13.5" /></template>
              彻底删除
            </NButton>
          </div>
        </div>
      </div>
    </div>
  </SiteLayout>
</template>
