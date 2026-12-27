<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import {
  onBeforeRouteLeave,
  onBeforeRouteUpdate,
  useRoute,
  useRouter,
} from 'vue-router'
import {
  NButton,
  NDrawer,
  NDrawerContent,
  NEmpty,
  NInput,
  NModal,
  NSpin,
  useDialog,
} from 'naive-ui'
import {
  AlertCircle,
  ArrowLeft,
  Columns2,
  Eye,
  FileText,
  Folder,
  History,
  Link2,
  PanelLeft,
  PenLine,
  Save,
  Send,
} from 'lucide-vue-next'
import BrandMark from '@/components/common/BrandMark.vue'
import ThemeToggle from '@/components/common/ThemeToggle.vue'
import MarkdownEditor from '@/components/editor/MarkdownEditor.vue'
import MarkdownPreview from '@/components/editor/MarkdownPreview.vue'
import VersionHistoryDrawer from '@/components/editor/VersionHistoryDrawer.vue'
import { getDocDraft, publishDoc, saveDocDraft } from '@/api/docEdit'
import { getBookTree } from '@/api/docTree'
import { ApiError } from '@/api/http'
import type { DocDraft, DocTreeNode } from '@/types/doc'
import { toastError, toastSuccess } from '@/utils/feedback'
import { formatDateTime } from '@/utils/format'

type EditorMode = 'edit' | 'split' | 'preview'
type SaveState = 'idle' | 'dirty' | 'saving' | 'saved' | 'error'

const AUTO_SAVE_DELAY_MS = 1500

const route = useRoute()
const router = useRouter()
const dialog = useDialog()

const bookId = computed(() => String(route.params.bookId ?? ''))
const docId = computed(() => String(route.params.docId ?? ''))

const loading = ref(true)
const loadError = ref('')
const draftMeta = ref<DocDraft | null>(null)

const title = ref('')
const content = ref('')
const lastSavedTitle = ref('')
const lastSavedContent = ref('')
const lastSavedAtText = ref('')
const saveState = ref<SaveState>('idle')
const saveErrorMsg = ref('')

const mode = ref<EditorMode>('split')
const syncScroll = ref(true)

const treeDrawerOpen = ref(false)
const treeLoading = ref(false)
const treeNodes = ref<DocTreeNode[]>([])

const historyDrawerOpen = ref(false)
const publishModalOpen = ref(false)
const publishChangeLog = ref('')
const publishing = ref(false)

const previewRef = ref<InstanceType<typeof MarkdownPreview> | null>(null)

let autoSaveTimer: number | null = null
let suppressDirtyWatch = false

const isDirty = computed(
  () => title.value !== lastSavedTitle.value || content.value !== lastSavedContent.value,
)

const liveWordCount = computed(() => {
  const stripped = content.value.replace(/\s+/g, '')
  return stripped.length
})

const lineCount = computed(() => {
  if (!content.value) return 1
  return content.value.split('\n').length
})

const readerUrl = computed(() => {
  if (!draftMeta.value || !draftMeta.value.isPublished) return ''
  return `/@${draftMeta.value.ownerUsername}/${draftMeta.value.bookSlug}/${draftMeta.value.slug}`
})

const statusMeta = computed(() => {
  if (saveState.value === 'saving') {
    return {
      text: '保存中…',
      dotClass: 'bg-[var(--zg-accent)] animate-pulse',
      textClass: 'text-accent-text',
    }
  }
  if (saveState.value === 'error') {
    return {
      text: '保存失败 · 点击重试',
      dotClass: 'bg-[var(--zg-status-err)]',
      textClass: 'text-[var(--zg-status-err)]',
    }
  }
  if (isDirty.value) {
    return {
      text: '未保存修改',
      dotClass: 'bg-[var(--zg-status-warn)]',
      textClass: 'text-[var(--zg-status-warn)]',
    }
  }
  if (saveState.value === 'saved' && lastSavedAtText.value) {
    return {
      text: `已自动保存 ${lastSavedAtText.value}`,
      dotClass: 'bg-[var(--zg-status-ok)]',
      textClass: 'text-ink-muted',
    }
  }
  if (draftMeta.value?.isPublished && !draftMeta.value.hasUnpublishedChanges) {
    return {
      text: `已发布 v${draftMeta.value.currentVersionNo}`,
      dotClass: 'bg-[var(--zg-accent)]',
      textClass: 'text-accent-text',
    }
  }
  return {
    text: draftMeta.value?.isPublished ? '草稿有未发布改动' : '草稿',
    dotClass: draftMeta.value?.isPublished
      ? 'bg-[var(--zg-status-warn)]'
      : 'bg-[var(--zg-text-faint)]',
    textClass: 'text-ink-muted',
  }
})

function formatClock(date: Date): string {
  const h = String(date.getHours()).padStart(2, '0')
  const m = String(date.getMinutes()).padStart(2, '0')
  return `${h}:${m}`
}

function clearAutoSaveTimer(): void {
  if (autoSaveTimer !== null) {
    window.clearTimeout(autoSaveTimer)
    autoSaveTimer = null
  }
}

function scheduleAutoSave(): void {
  clearAutoSaveTimer()
  autoSaveTimer = window.setTimeout(() => {
    autoSaveTimer = null
    void flushSave()
  }, AUTO_SAVE_DELAY_MS)
}

function applyDraft(data: DocDraft): void {
  suppressDirtyWatch = true
  draftMeta.value = data
  title.value = data.title
  content.value = data.draftContent ?? ''
  lastSavedTitle.value = data.title
  lastSavedContent.value = data.draftContent ?? ''
  saveState.value = 'idle'
  saveErrorMsg.value = ''
  if (data.updatedAt) {
    const parsed = new Date(data.updatedAt)
    lastSavedAtText.value = Number.isNaN(parsed.getTime()) ? '' : formatClock(parsed)
  }
  document.title = `${data.title || '未命名文档'} · 编辑 · 知阁`
  window.setTimeout(() => {
    suppressDirtyWatch = false
  }, 0)
}

async function loadDraft(targetDocId: string): Promise<void> {
  if (!targetDocId) return
  clearAutoSaveTimer()
  loading.value = true
  loadError.value = ''
  try {
    const data = await getDocDraft(targetDocId)
    applyDraft(data)
  } catch (error: unknown) {
    draftMeta.value = null
    loadError.value = error instanceof ApiError ? error.message : '加载文档草稿失败'
  } finally {
    loading.value = false
  }
}

async function loadBookTree(): Promise<void> {
  if (!bookId.value) return
  treeLoading.value = true
  try {
    treeNodes.value = await getBookTree(bookId.value)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '加载目录树失败')
  } finally {
    treeLoading.value = false
  }
}

function openTreeDrawer(): void {
  treeDrawerOpen.value = true
  void loadBookTree()
}

interface FlatTreeRow {
  node: DocTreeNode
  indent: number
}

const flatTreeRows = computed<FlatTreeRow[]>(() => {
  const rows: FlatTreeRow[] = []
  const visit = (nodes: DocTreeNode[], level: number) => {
    for (const node of nodes) {
      rows.push({ node, indent: level * 14 })
      if (node.children?.length) {
        visit(node.children, level + 1)
      }
    }
  }
  visit(treeNodes.value, 0)
  return rows
})

function switchToDoc(targetDocId: string): void {
  treeDrawerOpen.value = false
  if (targetDocId === docId.value) return
  void router.push(`/workspace/books/${bookId.value}/docs/${targetDocId}/edit`)
}

async function flushSave(manual = false): Promise<boolean> {
  clearAutoSaveTimer()
  if (!draftMeta.value) return false
  if (!isDirty.value) {
    if (manual) {
      saveState.value = 'saved'
      lastSavedAtText.value = formatClock(new Date())
      toastSuccess('草稿已是最新')
    }
    return true
  }

  const sendingTitle = title.value.trim() || '未命名文档'
  const sendingContent = content.value
  saveState.value = 'saving'
  saveErrorMsg.value = ''

  try {
    const updated = await saveDocDraft(docId.value, {
      title: sendingTitle,
      content: sendingContent,
    })
    lastSavedTitle.value = sendingTitle
    lastSavedContent.value = sendingContent
    draftMeta.value = updated

    if (title.value !== sendingTitle && title.value.trim() === sendingTitle) {
      suppressDirtyWatch = true
      title.value = sendingTitle
      window.setTimeout(() => {
        suppressDirtyWatch = false
      }, 0)
    }

    lastSavedAtText.value = formatClock(new Date())
    document.title = `${sendingTitle} · 编辑 · 知阁`

    if (isDirty.value) {
      saveState.value = 'dirty'
      scheduleAutoSave()
    } else {
      saveState.value = 'saved'
      if (manual) {
        toastSuccess('草稿已保存')
      }
    }
    return true
  } catch (error: unknown) {
    saveState.value = 'error'
    saveErrorMsg.value = error instanceof ApiError ? error.message : '自动保存失败'
    if (manual) {
      toastError(saveErrorMsg.value)
    }
    return false
  }
}

watch([title, content], () => {
  if (suppressDirtyWatch || loading.value || !draftMeta.value) return
  if (isDirty.value) {
    saveState.value = 'dirty'
    scheduleAutoSave()
  }
})

function openPublishModal(): void {
  if (!draftMeta.value) return
  publishChangeLog.value = ''
  publishModalOpen.value = true
}

async function handlePublish(): Promise<void> {
  if (!draftMeta.value || publishing.value) return
  publishing.value = true
  try {
    // 发布前确保最新未保存改动已落盘至草稿
    if (isDirty.value) {
      const saved = await flushSave(false)
      if (!saved) {
        toastError('发布前自动保存草稿失败，请重试')
        return
      }
    }
    const result = await publishDoc(docId.value, {
      changeLog: publishChangeLog.value.trim() || undefined,
    })
    draftMeta.value = {
      ...draftMeta.value,
      isPublished: true,
      hasUnpublishedChanges: false,
      currentVersionNo: result.versionNo,
      wordCount: result.wordCount,
      lastPublishedAt: result.lastPublishedAt,
      publishedContent: content.value,
    }
    saveState.value = 'idle'
    publishModalOpen.value = false
    toastSuccess(`已成功发布 v${result.versionNo}`)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '发布失败，请稍后重试')
  } finally {
    publishing.value = false
  }
}

function handleRestoredDraft(restored: DocDraft): void {
  clearAutoSaveTimer()
  applyDraft(restored)
  saveState.value = 'saved'
  lastSavedAtText.value = formatClock(new Date())
}

function handleEditorScrollLine(line: number): void {
  if (!syncScroll.value || mode.value !== 'split') return
  previewRef.value?.scrollToLine(line)
}

function handleBeforeUnload(event: BeforeUnloadEvent): void {
  if (!isDirty.value && saveState.value !== 'saving') return
  event.preventDefault()
  event.returnValue = ''
}

function confirmDiscardIfDirty(): Promise<boolean> {
  if (!isDirty.value && saveState.value !== 'saving') {
    return Promise.resolve(true)
  }
  return new Promise((resolve) => {
    let settled = false
    const finish = (value: boolean) => {
      if (settled) return
      settled = true
      resolve(value)
    }
    dialog.warning({
      title: '当前文档有未保存的修改',
      content: '离开将丢失尚未同步到服务器的草稿改动，是否确认离开？',
      positiveText: '放弃修改并离开',
      negativeText: '继续编辑',
      onPositiveClick: () => finish(true),
      onNegativeClick: () => finish(false),
      onClose: () => finish(false),
      onMaskClick: () => finish(false),
    })
  })
}

onBeforeRouteLeave(async () => {
  return confirmDiscardIfDirty()
})

onBeforeRouteUpdate(async (to, from) => {
  if (to.params.docId !== from.params.docId) {
    return confirmDiscardIfDirty()
  }
  return true
})

watch(
  docId,
  (nextId, prevId) => {
    if (nextId && nextId !== prevId) {
      void loadDraft(nextId)
    }
  },
  { immediate: true },
)

onMounted(() => {
  window.addEventListener('beforeunload', handleBeforeUnload)
})

onBeforeUnmount(() => {
  clearAutoSaveTimer()
  window.removeEventListener('beforeunload', handleBeforeUnload)
})
</script>

<template>
  <div class="flex h-screen flex-col overflow-hidden bg-canvas text-ink-primary">
    <!-- 顶部 56px 玻璃态编辑顶栏 -->
    <header class="zg-glass-header flex shrink-0 items-center justify-between gap-2 px-3 sm:gap-3 sm:px-4">
      <!-- 左侧：返回 / 目录切换 / 标题输入 -->
      <div class="flex min-w-0 flex-1 items-center gap-1.5 sm:gap-2.5">
        <RouterLink
          :to="`/workspace/books/${bookId}`"
          class="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-control text-ink-secondary transition-colors hover:bg-[var(--zg-bg-hover)] hover:text-ink-primary"
          title="返回知识库管理"
        >
          <ArrowLeft :size="16" />
        </RouterLink>

        <button
          type="button"
          class="inline-flex h-8 w-8 shrink-0 items-center justify-center rounded-control border-0 bg-transparent text-ink-secondary transition-colors hover:bg-[var(--zg-bg-hover)] hover:text-ink-primary cursor-pointer"
          title="切换同库文档"
          aria-label="打开文档目录"
          @click="openTreeDrawer"
        >
          <PanelLeft :size="16" />
        </button>

        <div class="hidden shrink-0 sm:flex">
          <BrandMark :size="20" />
        </div>

        <input
          v-if="draftMeta"
          v-model="title"
          type="text"
          maxlength="128"
          placeholder="输入文档标题…"
          class="min-w-0 flex-1 rounded-control border border-transparent bg-transparent px-2 py-1 text-[14.5px] font-semibold tracking-tight text-ink-primary outline-none transition-colors hover:border-line focus:border-[var(--zg-accent)] focus:bg-subtle sm:max-w-[320px]"
        />
        <span v-else class="truncate text-[13.5px] font-medium text-ink-muted">
          文档编辑器
        </span>

        <!-- 保存状态徽章 -->
        <button
          v-if="draftMeta"
          type="button"
          class="hidden shrink-0 items-center gap-1.5 rounded-full border border-transparent bg-subtle px-2.5 py-1 text-[11.5px] font-medium transition-colors lg:inline-flex"
          :class="[
            statusMeta.textClass,
            saveState === 'error' ? 'cursor-pointer border-[var(--zg-callout-danger-border)]' : 'cursor-default',
          ]"
          :title="saveState === 'error' ? saveErrorMsg : ''"
          @click="saveState === 'error' ? flushSave(true) : undefined"
        >
          <span class="h-[6px] w-[6px] rounded-full" :class="statusMeta.dotClass" />
          <span>{{ statusMeta.text }}</span>
        </button>
      </div>

      <!-- 右侧：视图切换 / 历史 / 去阅读 / 主题 / 发布 -->
      <div class="flex shrink-0 items-center gap-1.5 sm:gap-2">
        <!-- 模式切换 -->
        <div
          v-if="draftMeta"
          class="hidden items-center rounded-control border border-line bg-subtle p-0.5 md:inline-flex"
          role="group"
          aria-label="编辑模式"
        >
          <button
            type="button"
            class="zg-mode-btn"
            :class="{ 'is-active': mode === 'edit' }"
            title="纯编辑"
            @click="mode = 'edit'"
          >
            <PenLine :size="13.5" />
            <span class="hidden xl:inline">编辑</span>
          </button>
          <button
            type="button"
            class="zg-mode-btn"
            :class="{ 'is-active': mode === 'split' }"
            title="分栏预览"
            @click="mode = 'split'"
          >
            <Columns2 :size="13.5" />
            <span class="hidden xl:inline">分栏</span>
          </button>
          <button
            type="button"
            class="zg-mode-btn"
            :class="{ 'is-active': mode === 'preview' }"
            title="纯预览"
            @click="mode = 'preview'"
          >
            <Eye :size="13.5" />
            <span class="hidden xl:inline">预览</span>
          </button>
        </div>

        <NButton
          v-if="draftMeta"
          size="small"
          quaternary
          class="hidden sm:inline-flex"
          title="立即保存草稿 (Ctrl+S)"
          :loading="saveState === 'saving'"
          @click="flushSave(true)"
        >
          <template #icon><Save :size="14" /></template>
        </NButton>

        <NButton
          v-if="draftMeta"
          size="small"
          secondary
          @click="historyDrawerOpen = true"
        >
          <template #icon><History :size="14" /></template>
          <span class="hidden md:inline">历史版本</span>
        </NButton>

        <RouterLink v-if="readerUrl" :to="readerUrl">
          <NButton size="small" secondary>
            <template #icon><Eye :size="14" /></template>
            <span class="hidden md:inline">去阅读</span>
          </NButton>
        </RouterLink>

        <ThemeToggle />

        <NButton
          v-if="draftMeta"
          type="primary"
          size="small"
          :loading="publishing"
          @click="openPublishModal"
        >
          <template #icon><Send :size="13.5" /></template>
          发布
        </NButton>
      </div>
    </header>

    <!-- 加载中 / 错误状态 -->
    <div v-if="loading" class="flex flex-1 items-center justify-center">
      <NSpin description="正在加载文档草稿…" />
    </div>

    <div
      v-else-if="loadError || !draftMeta"
      class="flex flex-1 flex-col items-center justify-center px-6 text-center"
    >
      <AlertCircle :size="28" class="text-[var(--zg-status-err)]" />
      <h2 class="mt-3 text-[16px] font-semibold text-ink-primary">无法打开文档编辑器</h2>
      <p class="mt-1.5 max-w-[380px] text-[13.5px] text-ink-muted">{{ loadError || '文档不存在' }}</p>
      <div class="mt-5 flex items-center gap-2">
        <RouterLink :to="`/workspace/books/${bookId}`">
          <NButton secondary>返回知识库</NButton>
        </RouterLink>
        <NButton type="primary" @click="loadDraft(docId)">重试</NButton>
      </div>
    </div>

    <!-- 主编辑画布 -->
    <template v-else>
      <div
        class="grid min-h-0 flex-1 overflow-hidden"
        :class="
          mode === 'split'
            ? 'grid-cols-1 md:grid-cols-2'
            : 'grid-cols-1'
        "
      >
        <section
          v-show="mode !== 'preview'"
          class="min-h-0 min-w-0 overflow-hidden"
          :class="mode === 'split' ? 'border-r border-line' : ''"
        >
          <MarkdownEditor
            v-model="content"
            @save="flushSave(true)"
            @scroll-line="handleEditorScrollLine"
          />
        </section>

        <section
          v-show="mode !== 'edit'"
          class="min-h-0 min-w-0 overflow-hidden"
          :class="mode === 'split' ? 'hidden md:block' : 'block'"
        >
          <MarkdownPreview ref="previewRef" :markdown="content" />
        </section>
      </div>

      <!-- 底部极简状态栏 -->
      <footer class="flex h-7 shrink-0 items-center justify-between gap-4 border-t border-line-subtle bg-subtle px-4 text-[11px] text-ink-faint">
        <div class="flex items-center gap-3 font-mono">
          <span>{{ liveWordCount }} 字</span>
          <span>{{ lineCount }} 行</span>
          <span v-if="draftMeta.isPublished" class="hidden sm:inline">
            线上版本 v{{ draftMeta.currentVersionNo }}
            <template v-if="draftMeta.lastPublishedAt">
              · {{ formatDateTime(draftMeta.lastPublishedAt) }}
            </template>
          </span>
        </div>

        <div class="flex items-center gap-3">
          <label
            v-if="mode === 'split'"
            class="hidden cursor-pointer items-center gap-1.5 select-none md:inline-flex"
          >
            <input v-model="syncScroll" type="checkbox" class="accent-[var(--zg-accent)]" />
            <span>同步滚动</span>
          </label>
          <span class="hidden sm:inline">Ctrl+S 立即保存</span>
        </div>
      </footer>
    </template>

    <!-- 左侧同库文档切换抽屉 -->
    <NDrawer v-model:show="treeDrawerOpen" :width="300" placement="left">
      <NDrawerContent :title="draftMeta?.bookName || '知识库目录'" closable :native-scrollbar="false">
        <div v-if="treeLoading" class="flex h-40 items-center justify-center">
          <NSpin size="small" />
        </div>
        <NEmpty v-else-if="flatTreeRows.length === 0" description="暂无目录节点" />
        <ul v-else class="space-y-0.5">
          <li v-for="{ node, indent } in flatTreeRows" :key="node.id">
            <button
              v-if="node.nodeType === 'DOC'"
              type="button"
              class="flex w-full items-center gap-2 rounded-control px-2.5 py-1.5 text-left text-[13px] transition-colors cursor-pointer"
              :style="{ paddingLeft: `${10 + indent}px` }"
              :class="
                node.id === docId
                  ? 'bg-accent-soft font-semibold text-accent-text'
                  : 'text-ink-secondary hover:bg-[var(--zg-bg-hover)] hover:text-ink-primary'
              "
              @click="switchToDoc(node.id)"
            >
              <FileText :size="13.5" class="shrink-0" />
              <span class="min-w-0 flex-1 truncate">{{ node.title }}</span>
              <span
                class="h-[5.5px] w-[5.5px] shrink-0 rounded-full"
                :class="
                  !node.isPublished
                    ? 'bg-[var(--zg-text-faint)]'
                    : node.hasUnpublishedChanges
                      ? 'bg-[var(--zg-status-warn)]'
                      : 'bg-[var(--zg-accent)]'
                "
              />
            </button>
            <div
              v-else
              class="flex items-center gap-2 px-2.5 py-1.5 text-[12.5px] text-ink-faint"
              :style="{ paddingLeft: `${10 + indent}px` }"
            >
              <Folder v-if="node.nodeType === 'GROUP'" :size="13.5" class="shrink-0" />
              <Link2 v-else :size="13" class="shrink-0" />
              <span class="truncate font-medium">{{ node.title }}</span>
            </div>
          </li>
        </ul>
      </NDrawerContent>
    </NDrawer>

    <!-- 历史版本 Diff 与回滚抽屉 -->
    <VersionHistoryDrawer
      v-if="draftMeta"
      v-model:show="historyDrawerOpen"
      :doc-id="docId"
      :current-draft-content="content"
      :current-draft-title="title"
      :current-version-no="draftMeta.currentVersionNo"
      @restored="handleRestoredDraft"
    />

    <!-- 发布弹窗 -->
    <NModal
      v-model:show="publishModalOpen"
      preset="card"
      title="发布文档"
      :bordered="false"
      class="w-full max-w-[440px]"
      :mask-closable="!publishing"
      :closable="!publishing"
    >
      <div class="space-y-4">
        <p class="text-[13px] leading-[1.6] text-ink-secondary">
          发布后将同步当前草稿至线上阅读站，并生成新的历史版本快照（单文档最多保留最近 50 版）。
        </p>

        <div>
          <label class="mb-1.5 block text-[12.5px] font-medium text-ink-primary">
            发布备注（可选）
          </label>
          <NInput
            v-model:value="publishChangeLog"
            placeholder="例如：补充 Redis 穿透场景示例代码"
            maxlength="256"
            show-count
            :disabled="publishing"
            @keyup.enter="handlePublish"
          />
        </div>

        <div class="flex items-center justify-end gap-2 pt-1">
          <NButton secondary :disabled="publishing" @click="publishModalOpen = false">
            取消
          </NButton>
          <NButton type="primary" :loading="publishing" @click="handlePublish">
            <template #icon><Send :size="13.5" /></template>
            确认发布
          </NButton>
        </div>
      </div>
    </NModal>
  </div>
</template>

<style scoped>
.zg-mode-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 26px;
  padding: 0 8px;
  border-radius: 6px;
  border: 0;
  background: transparent;
  color: var(--zg-text-muted);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color 120ms var(--zg-ease), color 120ms var(--zg-ease);
}

.zg-mode-btn:hover {
  color: var(--zg-text-primary);
}

.zg-mode-btn.is-active {
  background-color: var(--zg-bg-elevated);
  color: var(--zg-accent-text);
  box-shadow: var(--zg-shadow-soft);
}
</style>
