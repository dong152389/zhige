<script setup lang="ts">
/**
 * 笔记发布历史版本抽屉组件。
 * 展示最近最多 50 版发布快照列表，支持与当前草稿进行行级 Diff 对比、仅看差异筛选以及回滚至草稿。
 */
import { computed, ref, watch } from 'vue'
import {
  NButton,
  NDrawer,
  NDrawerContent,
  NEmpty,
  NSpin,
  NTag,
  useDialog,
} from 'naive-ui'
import { diffLines } from 'diff'
import { History, RotateCcw } from 'lucide-vue-next'
import { discardNoteDraft, getNoteVersion, listNoteVersions, restoreNoteVersion } from '@/api/notes'
import { ApiError } from '@/api/http'
import type { NoteDraft, NoteVersionDetail, NoteVersionSummary } from '@/types/note'
import { toastError, toastSuccess } from '@/utils/feedback'
import { formatDateTime } from '@/utils/format'

const props = defineProps<{
  show: boolean
  docId: string
  currentDraftContent: string
  currentDraftTitle: string
  currentVersionNo: number
  hasUnpublishedChanges?: boolean
}>()

const emit = defineEmits<{
  (e: 'update:show', value: boolean): void
  (e: 'restored', draft: NoteDraft): void
  (e: 'discarded', draft: NoteDraft): void
}>()

const dialog = useDialog()

const loadingList = ref(false)
const listError = ref('')
const versions = ref<NoteVersionSummary[]>([])

const selectedVersionId = ref<string | null>(null)
const loadingDetail = ref(false)
const detailError = ref('')
const versionCache = new Map<string, NoteVersionDetail>()
const selectedDetail = ref<NoteVersionDetail | null>(null)
const restoring = ref(false)
const discarding = ref(false)
const onlyChanges = ref(false)

/** 行级 Diff 视图单行数据结构。 */
interface DiffRow {
  type: 'same' | 'added' | 'removed'
  oldLine: number | null
  newLine: number | null
  text: string
}

const diffData = computed<{
  rows: DiffRow[]
  addedCount: number
  removedCount: number
  isIdentical: boolean
}>(() => {
  if (!selectedDetail.value) {
    return { rows: [], addedCount: 0, removedCount: 0, isIdentical: true }
  }

  const parts = diffLines(selectedDetail.value.content ?? '', props.currentDraftContent ?? '')
  const rows: DiffRow[] = []
  let oldCursor = 1
  let newCursor = 1
  let addedCount = 0
  let removedCount = 0

  for (const part of parts) {
    const rawLines = part.value.split('\n')
    // diffLines 末尾换行会产生多余空项
    if (rawLines.length > 0 && rawLines[rawLines.length - 1] === '') {
      rawLines.pop()
    }
    for (const line of rawLines) {
      if (part.added) {
        rows.push({ type: 'added', oldLine: null, newLine: newCursor, text: line })
        newCursor += 1
        addedCount += 1
      } else if (part.removed) {
        rows.push({ type: 'removed', oldLine: oldCursor, newLine: null, text: line })
        oldCursor += 1
        removedCount += 1
      } else {
        rows.push({ type: 'same', oldLine: oldCursor, newLine: newCursor, text: line })
        oldCursor += 1
        newCursor += 1
      }
    }
  }

  const titleSame = selectedDetail.value.title === props.currentDraftTitle
  return {
    rows,
    addedCount,
    removedCount,
    isIdentical: addedCount === 0 && removedCount === 0 && titleSame,
  }
})

const visibleRows = computed<DiffRow[]>(() => {
  const all = diffData.value.rows
  if (!onlyChanges.value) return all

  const keep = new Set<number>()
  all.forEach((row, idx) => {
    if (row.type !== 'same') {
      for (let k = Math.max(0, idx - 2); k <= Math.min(all.length - 1, idx + 2); k += 1) {
        keep.add(k)
      }
    }
  })
  return all.filter((_, idx) => keep.has(idx))
})

/**
 * 拉取并缓存指定历史版本的详情快照。
 *
 * @param versionId 目标版本快照主键 ID
 * @returns 异步加载完成后的 Promise
 */
async function fetchVersionDetail(versionId: string): Promise<void> {
  selectedVersionId.value = versionId
  detailError.value = ''

  const cached = versionCache.get(versionId)
  if (cached) {
    selectedDetail.value = cached
    return
  }

  loadingDetail.value = true
  try {
    const detail = await getNoteVersion(props.docId, versionId)
    versionCache.set(versionId, detail)
    if (selectedVersionId.value === versionId) {
      selectedDetail.value = detail
    }
  } catch (error: unknown) {
    if (selectedVersionId.value === versionId) {
      selectedDetail.value = null
      detailError.value = error instanceof ApiError ? error.message : '加载版本内容失败'
    }
  } finally {
    if (selectedVersionId.value === versionId) {
      loadingDetail.value = false
    }
  }
}

/**
 * 加载当前笔记的全部发布历史版本列表，并自动选中最新版本详情。
 *
 * @returns 异步加载完成后的 Promise
 */
async function loadVersions(): Promise<void> {
  if (!props.docId) return
  loadingList.value = true
  listError.value = ''
  selectedDetail.value = null
  detailError.value = ''
  try {
    const list = await listNoteVersions(props.docId)
    versions.value = list
    if (list.length > 0) {
      await fetchVersionDetail(list[0]!.id)
    } else {
      selectedVersionId.value = null
    }
  } catch (error: unknown) {
    listError.value = error instanceof ApiError ? error.message : '获取历史版本失败'
    versions.value = []
  } finally {
    loadingList.value = false
  }
}

/** 弹出二次确认框，放弃当前所有未发布的草稿修改并还原为当前线上版本。 */
function confirmDiscardToPublished(): void {
  if (discarding.value) return

  dialog.warning({
    title: `放弃未发布草稿，还原为线上 v${props.currentVersionNo}？`,
    content:
      '将丢弃当前所有未发布的草稿改动，并清除「有未发布的草稿」标记，此操作不可撤销。',
    positiveText: '确认还原',
    negativeText: '取消',
    onPositiveClick: async () => {
      discarding.value = true
      try {
        const updatedDraft = await discardNoteDraft(props.docId)
        toastSuccess(`已还原为线上版本 v${props.currentVersionNo}`)
        emit('discarded', updatedDraft)
        emit('update:show', false)
      } catch (error: unknown) {
        toastError(error instanceof ApiError ? error.message : '还原失败，请稍后重试')
      } finally {
        discarding.value = false
      }
    },
  })
}

/** 弹出二次确认框，将当前选中的历史版本内容回滚写入草稿（不直接覆盖线上版本）。 */
function confirmRestore(): void {
  const detail = selectedDetail.value
  if (!detail || restoring.value) return

  dialog.warning({
    title: `将版本 v${detail.versionNo} 回滚到当前草稿？`,
    content:
      '此操作只会将该版本的标题与正文写入当前草稿，不会立即覆盖线上已发布页面。请在确认内容无误后再点击「发布」。',
    positiveText: '确认回滚至草稿',
    negativeText: '取消',
    onPositiveClick: async () => {
      restoring.value = true
      try {
        const updatedDraft = await restoreNoteVersion(props.docId, detail.id)
        toastSuccess(`已将 v${detail.versionNo} 回滚至当前草稿`)
        emit('restored', updatedDraft)
        emit('update:show', false)
      } catch (error: unknown) {
        toastError(error instanceof ApiError ? error.message : '回滚失败，请稍后重试')
      } finally {
        restoring.value = false
      }
    },
  })
}

watch(
  () => props.show,
  (isOpen) => {
    if (isOpen) {
      void loadVersions()
    }
  },
)

watch(
  () => props.docId,
  () => {
    versionCache.clear()
    versions.value = []
    selectedVersionId.value = null
    selectedDetail.value = null
  },
)
</script>

<template>
  <NDrawer
    :show="show"
    :width="920"
    style="max-width: 96vw"
    placement="right"
    @update:show="emit('update:show', $event)"
  >
    <NDrawerContent :native-scrollbar="false" closable>
      <template #header>
        <div class="flex items-center gap-2.5">
          <History :size="17" class="text-accent-text" />
          <span class="text-[15px] font-semibold text-ink-primary">发布历史版本</span>
          <span class="rounded bg-muted px-1.5 py-0.5 font-mono text-[11px] text-ink-muted">
            最近最多 50 版
          </span>
        </div>
      </template>

      <div v-if="loadingList" class="flex h-[320px] items-center justify-center">
        <NSpin description="正在加载历史版本…" />
      </div>

      <div
        v-else-if="listError"
        class="flex h-[280px] flex-col items-center justify-center gap-3 text-center"
      >
        <p class="text-[13.5px] text-[var(--zg-status-err)]">{{ listError }}</p>
        <NButton size="small" secondary @click="loadVersions">重新加载</NButton>
      </div>

      <div
        v-else-if="versions.length === 0"
        class="flex h-[320px] items-center justify-center"
      >
        <NEmpty description="尚未发布过任何版本，点击右上角「发布」即可生成首个快照。" />
      </div>

      <div v-else class="grid min-h-[540px] grid-cols-1 gap-4 md:grid-cols-[248px_1fr]">
        <!-- 左侧版本列表 -->
        <aside class="flex flex-col gap-1.5 overflow-y-auto border-b border-line pb-3 md:border-b-0 md:border-r md:pb-0 md:pr-3">
          <button
            v-for="ver in versions"
            :key="ver.id"
            type="button"
            class="flex w-full flex-col gap-1 rounded-control border px-3 py-2.5 text-left transition-colors cursor-pointer"
            :class="
              selectedVersionId === ver.id
                ? 'border-[var(--zg-accent)] bg-accent-soft'
                : 'border-transparent bg-subtle hover:border-line hover:bg-[var(--zg-bg-hover)]'
            "
            @click="fetchVersionDetail(ver.id)"
          >
            <div class="flex items-center justify-between gap-2">
              <span class="font-mono text-[12.5px] font-semibold text-ink-primary">
                v{{ ver.versionNo }}
              </span>
              <NTag
                v-if="ver.versionNo === currentVersionNo"
                size="tiny"
                type="success"
                :bordered="false"
              >
                线上
              </NTag>
            </div>
            <div class="truncate text-[12.5px] text-ink-secondary">
              {{ ver.changeLog || ver.title || '发布快照' }}
            </div>
            <div class="font-mono text-[11px] text-ink-faint">
              {{ formatDateTime(ver.createdAt) }}
            </div>
          </button>
        </aside>

        <!-- 右侧 Diff 对比区 -->
        <section class="flex min-w-0 flex-col gap-3">
          <div v-if="loadingDetail" class="flex h-[320px] items-center justify-center">
            <NSpin description="正在读取快照内容…" />
          </div>

          <div
            v-else-if="detailError"
            class="flex h-[240px] flex-col items-center justify-center gap-2 text-center"
          >
            <p class="text-[13px] text-[var(--zg-status-err)]">{{ detailError }}</p>
            <NButton
              v-if="selectedVersionId"
              size="tiny"
              secondary
              @click="fetchVersionDetail(selectedVersionId)"
            >
              重试
            </NButton>
          </div>

          <template v-else-if="selectedDetail">
            <!-- 顶部操作栏 -->
            <div class="flex flex-wrap items-center justify-between gap-3 rounded-control border border-line bg-subtle px-3.5 py-2.5">
              <div class="min-w-0">
                <div class="flex flex-wrap items-center gap-2">
                  <span class="font-mono text-[13px] font-semibold text-ink-primary">
                    v{{ selectedDetail.versionNo }}
                  </span>
                  <span class="text-[12px] text-ink-faint">→ 当前草稿</span>
                  <span class="rounded bg-[var(--zg-status-ok-bg)] px-1.5 py-0.5 font-mono text-[11px] font-medium text-[var(--zg-status-ok)]">
                    +{{ diffData.addedCount }}
                  </span>
                  <span class="rounded bg-[var(--zg-status-err-bg)] px-1.5 py-0.5 font-mono text-[11px] font-medium text-[var(--zg-status-err)]">
                    -{{ diffData.removedCount }}
                  </span>
                </div>
                <div class="mt-1 truncate text-[12px] text-ink-muted">
                  标题：{{ selectedDetail.title }}
                  <span v-if="selectedDetail.changeLog"> · 备注：{{ selectedDetail.changeLog }}</span>
                </div>
              </div>

              <div class="flex shrink-0 items-center gap-2">
                <NButton
                  size="tiny"
                  quaternary
                  @click="onlyChanges = !onlyChanges"
                >
                  {{ onlyChanges ? '显示全文' : '仅看差异' }}
                </NButton>
                <NButton
                  v-if="hasUnpublishedChanges && selectedDetail.versionNo === currentVersionNo"
                  type="warning"
                  size="small"
                  secondary
                  :loading="discarding"
                  @click="confirmDiscardToPublished"
                >
                  <template #icon><RotateCcw :size="13.5" /></template>
                  还原为线上 v{{ currentVersionNo }}
                </NButton>
                <NButton
                  v-else
                  type="primary"
                  size="small"
                  :loading="restoring"
                  :disabled="diffData.isIdentical"
                  @click="confirmRestore"
                >
                  <template #icon><RotateCcw :size="13.5" /></template>
                  回滚到当前草稿
                </NButton>
              </div>
            </div>

            <!-- 标题差异提示 -->
            <div
              v-if="selectedDetail.title !== currentDraftTitle"
              class="rounded-control border border-line bg-elevated px-3.5 py-2 text-[12.5px]"
            >
              <span class="text-ink-muted">标题变化：</span>
              <span class="rounded bg-[var(--zg-status-err-bg)] px-1.5 py-0.5 text-[var(--zg-status-err)] line-through">
                {{ selectedDetail.title }}
              </span>
              <span class="mx-1.5 text-ink-faint">→</span>
              <span class="rounded bg-[var(--zg-status-ok-bg)] px-1.5 py-0.5 text-[var(--zg-status-ok)]">
                {{ currentDraftTitle }}
              </span>
            </div>

            <div
              v-if="diffData.isIdentical"
              class="rounded-control border border-line bg-subtle px-4 py-8 text-center text-[13px] text-ink-muted"
            >
              当前草稿与 v{{ selectedDetail.versionNo }} 内容完全一致。
            </div>

            <div
              v-else
              class="max-h-[calc(100vh-240px)] overflow-auto rounded-control border border-line bg-elevated font-mono text-[12.5px] leading-[1.6]"
            >
              <div
                v-for="(row, idx) in visibleRows"
                :key="idx"
                class="flex min-w-max border-b border-line-subtle last:border-b-0"
                :class="
                  row.type === 'added'
                    ? 'bg-[var(--zg-status-ok-bg)] text-ink-primary'
                    : row.type === 'removed'
                      ? 'bg-[var(--zg-status-err-bg)] text-ink-primary'
                      : 'text-ink-secondary'
                "
              >
                <span class="w-10 shrink-0 select-none border-r border-line-subtle px-1.5 text-right text-[11px] text-ink-faint">
                  {{ row.oldLine ?? '' }}
                </span>
                <span class="w-10 shrink-0 select-none border-r border-line-subtle px-1.5 text-right text-[11px] text-ink-faint">
                  {{ row.newLine ?? '' }}
                </span>
                <span
                  class="w-5 shrink-0 select-none text-center font-semibold"
                  :class="
                    row.type === 'added'
                      ? 'text-[var(--zg-status-ok)]'
                      : row.type === 'removed'
                        ? 'text-[var(--zg-status-err)]'
                        : 'text-ink-faint'
                  "
                >
                  {{ row.type === 'added' ? '+' : row.type === 'removed' ? '-' : ' ' }}
                </span>
                <span class="whitespace-pre pr-4">{{ row.text || ' ' }}</span>
              </div>
            </div>
          </template>
        </section>
      </div>
    </NDrawerContent>
  </NDrawer>
</template>
