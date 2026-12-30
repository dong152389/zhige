<script setup lang="ts">
/**
 * 笔记历史快照抽屉组件（时间轴快照风）。
 * 按发布日期分组展示最近最多 50 条历史快照时间轴，支持与当前草稿行级 Diff 对比、仅看差异筛选、回滚至草稿及放弃未发布改动。
 */
import { computed, ref, watch } from 'vue'
import {
  NButton,
  NDrawer,
  NDrawerContent,
  NEmpty,
  NSpin,
  useDialog,
} from 'naive-ui'
import { diffLines } from 'diff'
import { Clock, History, RotateCcw } from 'lucide-vue-next'
import { discardNoteDraft, getNoteVersion, listNoteVersions, restoreNoteVersion } from '@/api/notes'
import { ApiError } from '@/api/http'
import type { NoteDraft, NoteVersionDetail, NoteVersionSummary } from '@/types/note'
import { toastError, toastSuccess } from '@/utils/feedback'
import {
  formatDateTime,
  formatRelativeTime,
  formatSnapshotTimestamp,
  formatTimeOnly,
  formatTimelineDayLabel,
} from '@/utils/format'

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

/** 时间轴按天分组结构定义。 */
interface TimelineDayGroup {
  /** 稳定日期分组键（如 YYYY-MM-DD） */
  key: string
  /** 中文日期分组标题（如「今天」「昨天」「12月28日」） */
  label: string
  /** 当日按时间倒序排列的历史快照列表 */
  items: NoteVersionSummary[]
}

/** 行级 Diff 视图单行数据结构。 */
interface DiffRow {
  type: 'same' | 'added' | 'removed'
  oldLine: number | null
  newLine: number | null
  text: string
}

/** 将历史快照列表按发布日期聚合为时间轴分组。 */
const timelineGroups = computed<TimelineDayGroup[]>(() => {
  const groups: TimelineDayGroup[] = []
  const groupMap = new Map<string, TimelineDayGroup>()

  for (const item of versions.value) {
    const { key, label } = formatTimelineDayLabel(item.createdAt)
    let group = groupMap.get(key)
    if (!group) {
      group = { key, label, items: [] }
      groupMap.set(key, group)
      groups.push(group)
    }
    group.items.push(item)
  }

  return groups
})

/**
 * 为指定历史快照生成可读名称：优先取变更备注，其次回退为人性化快照时间戳。
 *
 * @param snapshot 历史快照摘要或详情对象
 * @returns 适合弹窗与对比栏展示的快照名称
 */
function resolveSnapshotLabel(snapshot: Pick<NoteVersionSummary, 'changeLog' | 'createdAt'>): string {
  const noteText = snapshot.changeLog?.trim()
  if (noteText) return noteText
  return formatSnapshotTimestamp(snapshot.createdAt)
}

/**
 * 判断时间字符串是否属于今天，用于决定是否在时间轴节点旁补充相对时间提示。
 *
 * @param value 待判断的时间字符串
 * @returns 属于今天时返回 true
 */
function isTodaySnapshot(value?: string | null): boolean {
  return formatTimelineDayLabel(value).label === '今天'
}

const selectedSnapshotLabel = computed(() =>
  selectedDetail.value ? resolveSnapshotLabel(selectedDetail.value) : '',
)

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
 * 拉取并缓存指定历史快照的正文详情。
 *
 * @param versionId 目标快照主键 ID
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
      detailError.value = error instanceof ApiError ? error.message : '加载快照内容失败'
    }
  } finally {
    if (selectedVersionId.value === versionId) {
      loadingDetail.value = false
    }
  }
}

/**
 * 加载当前笔记的全部历史快照列表，并自动选中最新一条快照详情。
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
    listError.value = error instanceof ApiError ? error.message : '获取历史快照失败'
    versions.value = []
  } finally {
    loadingList.value = false
  }
}

/** 弹出二次确认框，放弃当前所有未发布的草稿修改并还原为当前线上内容。 */
function confirmDiscardToPublished(): void {
  if (discarding.value) return

  dialog.warning({
    title: '放弃未发布草稿，还原为当前线上内容？',
    content:
      '将丢弃当前所有未发布的草稿改动，并清除「有未发布改动」标记，此操作不可撤销。',
    positiveText: '确认还原',
    negativeText: '取消',
    onPositiveClick: async () => {
      discarding.value = true
      try {
        const updatedDraft = await discardNoteDraft(props.docId)
        toastSuccess('已还原为当前线上内容')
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

/** 弹出二次确认框，将当前选中的历史快照内容回滚写入草稿（不直接覆盖线上页面）。 */
function confirmRestore(): void {
  const detail = selectedDetail.value
  if (!detail || restoring.value) return

  const label = resolveSnapshotLabel(detail)
  dialog.warning({
    title: `回滚至「${label}」的快照？`,
    content:
      '此操作只会将该快照的标题与正文写入当前草稿，不会立即覆盖线上已发布页面。请在确认内容无误后再点击「发布」。',
    positiveText: '确认回滚至草稿',
    negativeText: '取消',
    onPositiveClick: async () => {
      restoring.value = true
      try {
        const updatedDraft = await restoreNoteVersion(props.docId, detail.id)
        toastSuccess(`已将「${label}」快照回滚至当前草稿`)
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
    :width="940"
    style="max-width: 96vw"
    placement="right"
    @update:show="emit('update:show', $event)"
  >
    <NDrawerContent :native-scrollbar="false" closable>
      <template #header>
        <div class="flex items-center gap-2.5">
          <History :size="17" class="text-accent-text" />
          <span class="text-[15px] font-semibold text-ink-primary">历史快照</span>
          <span class="zg-tabular rounded-full bg-muted px-2 py-0.5 text-[11px] font-medium text-ink-muted">
            {{ versions.length > 0 ? `共 ${versions.length} 条 · 最多保留 50 条` : '最多保留 50 条' }}
          </span>
        </div>
      </template>

      <div v-if="loadingList" class="flex h-[320px] items-center justify-center">
        <NSpin description="正在加载历史快照…" />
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
        <NEmpty description="尚未发布过任何内容，点击右上角「发布」即可生成首个历史快照。" />
      </div>

      <div v-else class="grid min-h-[540px] grid-cols-1 gap-4 md:grid-cols-[276px_1fr]">
        <!-- 左侧：按日期分组的垂直时间轴 -->
        <aside class="vhd-timeline-rail">
          <div
            v-for="group in timelineGroups"
            :key="group.key"
            class="vhd-day-group"
          >
            <div class="vhd-day-label">
              <span>{{ group.label }}</span>
              <span class="vhd-day-count zg-tabular">{{ group.items.length }}</span>
            </div>

            <div class="vhd-day-track">
              <button
                v-for="ver in group.items"
                :key="ver.id"
                type="button"
                class="vhd-node"
                :class="{
                  'is-selected': selectedVersionId === ver.id,
                  'is-live': ver.versionNo === currentVersionNo,
                }"
                :title="formatDateTime(ver.createdAt)"
                @click="fetchVersionDetail(ver.id)"
              >
                <span class="vhd-dot" aria-hidden="true" />

                <div class="vhd-node-body">
                  <div class="vhd-node-top">
                    <span class="vhd-node-time zg-tabular">
                      {{ formatTimeOnly(ver.createdAt) }}
                    </span>
                    <span
                      v-if="isTodaySnapshot(ver.createdAt)"
                      class="vhd-node-rel"
                    >
                      {{ formatRelativeTime(ver.createdAt) }}
                    </span>

                    <span
                      v-if="ver.versionNo === currentVersionNo"
                      class="vhd-badge is-live"
                    >
                      当前线上
                    </span>
                    <span
                      v-else-if="ver.versionNo === 1"
                      class="vhd-badge is-initial"
                    >
                      首次发布
                    </span>
                  </div>

                  <p
                    v-if="ver.changeLog?.trim()"
                    class="vhd-node-summary"
                  >
                    {{ ver.changeLog.trim() }}
                  </p>
                  <p v-else class="vhd-node-summary is-muted">
                    {{ ver.versionNo === 1 ? '首次成稿发布' : '常规发布快照' }}
                  </p>
                </div>
              </button>
            </div>
          </div>
        </aside>

        <!-- 右侧：行级 Diff 对比区 -->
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
            <!-- 顶部快照对比信息与操作栏 -->
            <div class="flex flex-wrap items-center justify-between gap-3 rounded-control border border-line bg-subtle px-3.5 py-2.5">
              <div class="min-w-0 flex-1">
                <div class="flex flex-wrap items-center gap-2">
                  <span class="truncate text-[13px] font-semibold text-ink-primary">
                    {{ selectedSnapshotLabel }}
                  </span>
                  <span
                    v-if="selectedDetail.versionNo === currentVersionNo"
                    class="vhd-badge is-live"
                  >
                    当前线上
                  </span>
                  <span
                    v-else-if="selectedDetail.versionNo === 1"
                    class="vhd-badge is-initial"
                  >
                    首次发布
                  </span>
                  <span class="text-[12px] text-ink-faint">→ 当前草稿</span>
                  <span class="rounded bg-[var(--zg-status-ok-bg)] px-1.5 py-0.5 font-mono text-[11px] font-medium text-[var(--zg-status-ok)]">
                    +{{ diffData.addedCount }}
                  </span>
                  <span class="rounded bg-[var(--zg-status-err-bg)] px-1.5 py-0.5 font-mono text-[11px] font-medium text-[var(--zg-status-err)]">
                    -{{ diffData.removedCount }}
                  </span>
                </div>
                <div class="mt-1 flex flex-wrap items-center gap-x-2.5 gap-y-0.5 text-[11.5px] text-ink-muted">
                  <span class="zg-tabular inline-flex items-center gap-1 font-mono text-[11px] text-ink-faint">
                    <Clock :size="11" />
                    {{ formatDateTime(selectedDetail.createdAt) }}
                  </span>
                  <span class="truncate">标题：{{ selectedDetail.title }}</span>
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
                  还原为当前线上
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
                  回滚到此快照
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
              class="rounded-control border border-line bg-subtle px-4 py-10 text-center text-[13px] text-ink-muted"
            >
              当前草稿与「{{ selectedSnapshotLabel }}」快照内容完全一致。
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

<style scoped>
.vhd-timeline-rail {
  display: flex;
  flex-direction: column;
  gap: 16px;
  max-height: calc(100vh - 130px);
  overflow-y: auto;
  border-bottom: 1px solid var(--zg-border-default);
  padding-bottom: 14px;
}

@media (min-width: 768px) {
  .vhd-timeline-rail {
    border-bottom: 0;
    border-right: 1px solid var(--zg-border-default);
    padding-bottom: 12px;
    padding-right: 14px;
  }
}

.vhd-day-group {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.vhd-day-label {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 4px 2px 2px;
  font-size: 11.5px;
  font-weight: 620;
  letter-spacing: 0.015em;
  color: var(--zg-text-muted);
}

.vhd-day-count {
  font-family: var(--zg-font-mono);
  font-size: 10.5px;
  font-weight: 500;
  color: var(--zg-text-faint);
}

.vhd-day-track {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding-left: 15px;
}

/* 垂直时间轴细线 */
.vhd-day-track::before {
  content: "";
  position: absolute;
  top: 14px;
  bottom: 14px;
  left: 5px;
  width: 1px;
  background-color: var(--zg-border-default);
}

.vhd-node {
  position: relative;
  display: flex;
  width: 100%;
  padding: 9px 11px;
  border-radius: 9px;
  border: 1px solid transparent;
  background-color: transparent;
  text-align: left;
  cursor: pointer;
  transition:
    background-color 140ms var(--zg-ease),
    border-color 140ms var(--zg-ease),
    box-shadow 140ms var(--zg-ease);
}

.vhd-node:hover {
  background-color: var(--zg-bg-hover);
  border-color: var(--zg-border-subtle);
}

.vhd-node.is-selected {
  background-color: var(--zg-accent-soft);
  border-color: var(--zg-accent-border);
  box-shadow: var(--zg-shadow-soft);
}

.vhd-dot {
  position: absolute;
  left: -13.5px;
  top: 14px;
  width: 8px;
  height: 8px;
  border-radius: 999px;
  border: 1.5px solid var(--zg-border-strong);
  background-color: var(--zg-bg-canvas);
  transition:
    background-color 140ms var(--zg-ease),
    border-color 140ms var(--zg-ease),
    box-shadow 140ms var(--zg-ease);
}

.vhd-node.is-live .vhd-dot {
  border-color: var(--zg-accent);
  background-color: var(--zg-accent);
}

.vhd-node.is-selected .vhd-dot {
  border-color: var(--zg-accent);
  background-color: var(--zg-accent);
  box-shadow: 0 0 0 3px var(--zg-accent-soft);
}

.vhd-node-body {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
  flex: 1;
}

.vhd-node-top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}

.vhd-node-time {
  font-family: var(--zg-font-mono);
  font-size: 12px;
  font-weight: 600;
  color: var(--zg-text-primary);
  line-height: 1.25;
}

.vhd-node.is-selected .vhd-node-time {
  color: var(--zg-accent-text);
}

.vhd-node-rel {
  font-size: 11px;
  color: var(--zg-text-faint);
}

.vhd-badge {
  display: inline-flex;
  align-items: center;
  height: 18px;
  padding: 0 6px;
  border-radius: 999px;
  font-size: 10.5px;
  font-weight: 580;
  line-height: 1;
  white-space: nowrap;
}

.vhd-badge.is-live {
  background-color: var(--zg-status-ok-bg);
  color: var(--zg-status-ok);
}

.vhd-badge.is-initial {
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-muted);
}

.vhd-node-summary {
  margin: 0;
  font-size: 12.5px;
  line-height: 1.48;
  color: var(--zg-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.vhd-node-summary.is-muted {
  color: var(--zg-text-faint);
  font-size: 12px;
}
</style>
