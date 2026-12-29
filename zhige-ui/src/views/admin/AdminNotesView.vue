<script setup lang="ts">
/**
 * 管理后台文档与目录树工作台视图组件（`/admin/notes` 与 `/admin/notes/:slug`）。
 * 在独立后台布局内整合完整目录管理（新建/导入 `.md`/重命名/拖拽排序/还原草稿/移入回收站）
 * 与双模编辑器（Tiptap v3 可视化块级编辑 / CodeMirror 6 源码分栏）、草稿自动保存、发布与 50 版历史 Diff 回滚。
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import {
  onBeforeRouteLeave,
  onBeforeRouteUpdate,
  useRoute,
  useRouter,
} from 'vue-router'
import { NButton, NInput, NModal, NSelect, useDialog } from 'naive-ui'
import {
  Check,
  Code2,
  Columns2,
  ExternalLink,
  Eye,
  FilePlus2,
  FileText,
  Folder,
  FolderTree,
  Globe,
  History,
  Layers,
  LayoutTemplate,
  Loader2,
  Lock,
  PanelLeftClose,
  PanelLeftOpen,
  RotateCcw,
  Save,
  Send,
  SquarePen,
  Tag,
  X,
} from 'lucide-vue-next'
import { ApiError } from '@/api/http'
import {
  createNoteNode,
  discardNoteDraft,
  getNoteBySlug,
  getNoteDraft,
  getNoteTaxonomies,
  getNoteTree,
  publishNote,
  saveNoteDraft,
} from '@/api/notes'
import MarkdownEditor from '@/components/editor/MarkdownEditor.vue'
import MarkdownPreview from '@/components/editor/MarkdownPreview.vue'
import VisualMarkdownEditor from '@/components/editor/VisualMarkdownEditor.vue'
import VersionHistoryDrawer from '@/components/editor/VersionHistoryDrawer.vue'
import NoteSidebarTree from '@/components/notes/NoteSidebarTree.vue'
import AdminLayout from '@/layouts/AdminLayout.vue'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import { ErrorCode } from '@/types/api'
import type {
  NoteDetail,
  NoteDraft,
  NoteTreeNode,
  NoteVisibility,
} from '@/types/note'
import {
  ROOT_PARENT_ID,
  findFirstDocSlug,
  findNodeById,
  findTopSectionNode,
  isSelfOrDescendant,
  type TopSectionItem,
} from '@/utils/docTree'
import { toastError, toastSuccess, toastWarning } from '@/utils/feedback'
import { formatDateTime } from '@/utils/format'
import { getHueStyle } from '@/utils/palette'
import {
  MAX_NOTE_TAGS,
  areTagListsEqual,
  buildTaxonomyOptions,
  normalizeCategory,
  normalizeTags,
} from '@/utils/taxonomy'

/** 编辑器工作模式（可视化块级编辑 / 源码分栏编辑）。 */
type EditorMode = 'visual' | 'source'

/** 编辑器视图显示模式（纯编辑 / 分栏对照 / 纯预览，仅源码模式生效）。 */
type EditorViewMode = 'edit' | 'split' | 'preview'

/** 草稿保存状态标识。 */
type SaveState = 'saved' | 'dirty' | 'saving' | 'error'

/** 编辑模式偏好在 localStorage 中的持久化键名。 */
const EDITOR_MODE_STORAGE_KEY = 'zhige-editor-mode'

/**
 * 从 localStorage 安全读取上次选择的编辑模式偏好，异常或未设置时默认返回可视化模式。
 *
 * @returns 初始化的编辑模式（`'visual'` 或 `'source'`）
 */
function loadEditorModePreference(): EditorMode {
  try {
    const stored = window.localStorage.getItem(EDITOR_MODE_STORAGE_KEY)
    return stored === 'source' ? 'source' : 'visual'
  } catch (error: unknown) {
    console.warn('读取编辑模式偏好失败，将使用默认可视化模式：', error)
    return 'visual'
  }
}

/**
 * 将管理员当前选择的编辑模式偏好安全持久化至 localStorage。
 *
 * @param mode 目标编辑模式
 */
function persistEditorModePreference(mode: EditorMode): void {
  try {
    window.localStorage.setItem(EDITOR_MODE_STORAGE_KEY, mode)
  } catch (error: unknown) {
    console.warn('保存编辑模式偏好失败，可能处于无痕模式或存储不可用：', error)
  }
}

const route = useRoute()
const router = useRouter()
const dialog = useDialog()
const authStore = useAuthStore()
const siteStore = useSiteStore()

const treeNodes = ref<NoteTreeNode[]>([])
const treeLoading = ref(false)
const treeLoadedOnce = ref(false)
const sidebarCollapsed = ref(false)
const mobileTreeOpen = ref(false)

const note = ref<NoteDetail | null>(null)
const noteLoading = ref(false)
const noteError = ref('')

const editorMode = ref<EditorMode>(loadEditorModePreference())
const editorViewMode = ref<EditorViewMode>('split')
const draftLoading = ref(false)
const draftTitle = ref('')
const draftContent = ref('')
const draftVisibility = ref<NoteVisibility>('PUBLIC')
const draftCategory = ref('')
const draftTags = ref<string[]>([])
const availableCategories = ref<string[]>([])
const availableTags = ref<string[]>([])
const draftVersionNo = ref(0)
const draftIsPublished = ref(false)
const draftHasUnpublishedChanges = ref(false)
const draftUpdatedAt = ref<string | null>(null)
const lastSavedSnapshot = ref({
  title: '',
  content: '',
  visibility: 'PUBLIC' as NoteVisibility,
  category: '',
  tags: [] as string[],
})
const saveState = ref<SaveState>('saved')
const saveErrorMsg = ref('')

const categoryOptions = computed(() =>
  buildTaxonomyOptions(availableCategories.value, draftCategory.value ? [draftCategory.value] : []),
)
const tagOptions = computed(() => buildTaxonomyOptions(availableTags.value, draftTags.value))
const selectedCategory = computed<string | null>(() => draftCategory.value || null)

const editorRef = ref<InstanceType<typeof MarkdownEditor> | null>(null)
const visualEditorRef = ref<InstanceType<typeof VisualMarkdownEditor> | null>(null)
const previewRef = ref<InstanceType<typeof MarkdownPreview> | null>(null)

const historyOpen = ref(false)
const discardingDraft = ref(false)
const publishModalOpen = ref(false)
const publishChangeLog = ref('')
const publishing = ref(false)
const creatingFirst = ref(false)

let autoSaveTimer: number | null = null
let activeLoadSeq = 0

const currentSlug = computed(() => {
  const raw = route.params.slug
  return typeof raw === 'string' ? raw : ''
})

const preferredSectionSlug = computed(() =>
  typeof route.query.section === 'string' ? route.query.section.trim() : '',
)

const activeEmptySection = computed(() => {
  if (currentSlug.value || !preferredSectionSlug.value) return null
  return findTopSectionNode(treeNodes.value, preferredSectionSlug.value)
})

const isDirty = computed(
  () =>
    Boolean(note.value) &&
    !draftLoading.value &&
    (draftTitle.value !== lastSavedSnapshot.value.title ||
      draftContent.value !== lastSavedSnapshot.value.content ||
      draftVisibility.value !== lastSavedSnapshot.value.visibility ||
      normalizeCategory(draftCategory.value) !== lastSavedSnapshot.value.category ||
      !areTagListsEqual(normalizeTags(draftTags.value), lastSavedSnapshot.value.tags)),
)

const canDiscardDraft = computed(
  () => Boolean(note.value && draftIsPublished.value && (draftHasUnpublishedChanges.value || isDirty.value)),
)

const saveStatusLabel = computed(() => {
  if (saveState.value === 'saving') return '保存中…'
  if (saveState.value === 'error') return '保存失败'
  if (saveState.value === 'dirty' || isDirty.value) return '未保存'
  return '已保存'
})

/** 清理草稿自动保存防抖定时器。 */
function clearAutoSave(): void {
  if (autoSaveTimer !== null) {
    window.clearTimeout(autoSaveTimer)
    autoSaveTimer = null
  }
}

/** 同步当前文档标题至浏览器标签页标题。 */
function updateDocumentTitle(): void {
  const siteTitle = siteStore.site.title || '知阁'
  if (draftTitle.value.trim()) {
    document.title = `编辑：${draftTitle.value.trim()} · 管理后台 · ${siteTitle}`
  } else {
    document.title = `文档管理 · 管理后台 · ${siteTitle}`
  }
}

/**
 * 拉取完整后台目录树（含草稿、私密与未发布状态）并同步站点顶栏专题缓存。
 *
 * @returns 最新目录树节点列表
 */
async function fetchTree(): Promise<NoteTreeNode[]> {
  treeLoading.value = true
  try {
    const list = await getNoteTree()
    treeNodes.value = list
    treeLoadedOnce.value = true
    siteStore.setTopSectionsFromTree(list)
    return list
  } catch (error: unknown) {
    if (!treeLoadedOnce.value) {
      toastError(error instanceof ApiError ? error.message : '加载目录树失败')
    }
    treeLoadedOnce.value = true
    return treeNodes.value
  } finally {
    treeLoading.value = false
  }
}

/**
 * 拉取全站已有分类与标签候选列表，供编辑器元信息栏自动补全。
 *
 * @returns 异步加载完成后的 Promise
 */
async function loadTaxonomies(): Promise<void> {
  try {
    const data = await getNoteTaxonomies()
    availableCategories.value = data.categories ?? []
    availableTags.value = data.tags ?? []
  } catch {
    // 候选分类/标签加载失败不阻塞编辑，管理员仍可手动输入
  }
}

/**
 * 将后端返回的草稿对象同步至编辑器响应式状态与已保存基线快照。
 *
 * @param draft 后端返回的最新草稿数据
 */
function applyDraftState(draft: NoteDraft): void {
  const normalizedCategory = normalizeCategory(draft.category)
  const normalizedTags = normalizeTags(draft.tags)
  draftTitle.value = draft.title
  draftContent.value = draft.draftContent ?? ''
  draftVisibility.value = draft.visibility
  draftCategory.value = normalizedCategory
  draftTags.value = normalizedTags
  draftVersionNo.value = draft.currentVersionNo
  draftIsPublished.value = draft.isPublished
  draftHasUnpublishedChanges.value = draft.hasUnpublishedChanges
  draftUpdatedAt.value = draft.updatedAt
  lastSavedSnapshot.value = {
    title: draft.title,
    content: draft.draftContent ?? '',
    visibility: draft.visibility,
    category: normalizedCategory,
    tags: [...normalizedTags],
  }
  saveState.value = 'saved'
  saveErrorMsg.value = ''
  updateDocumentTitle()
}

/**
 * 聚焦当前激活模式对应的编辑器输入区域。
 *
 * @returns 异步等待挂载并完成聚焦后的 Promise
 */
async function focusActiveEditor(): Promise<void> {
  await nextTick()
  if (!note.value || draftLoading.value) return
  if (editorMode.value === 'visual') {
    visualEditorRef.value?.focus()
  } else if (editorViewMode.value !== 'preview') {
    editorRef.value?.focus()
  }
}

/**
 * 按 Slug 加载文档基础信息及其草稿内容，直接就绪进入管理编辑工作台。
 *
 * @param slug 目标文章唯一 Slug
 * @returns 异步加载完成后的 Promise
 */
async function loadDocForEdit(slug: string): Promise<void> {
  clearAutoSave()
  if (!slug) {
    note.value = null
    noteError.value = ''
    draftLoading.value = false
    updateDocumentTitle()
    return
  }

  const seq = ++activeLoadSeq
  noteLoading.value = true
  draftLoading.value = true
  noteError.value = ''

  try {
    const detail = await getNoteBySlug(slug)
    if (seq !== activeLoadSeq) return
    note.value = detail

    const [draft] = await Promise.all([getNoteDraft(detail.id), loadTaxonomies()])
    if (seq !== activeLoadSeq) return
    applyDraftState(draft)
  } catch (error: unknown) {
    if (seq !== activeLoadSeq) return
    note.value = null
    if (error instanceof ApiError) {
      if (error.status === 401 || error.code === ErrorCode.UNAUTHORIZED) {
        authStore.clearSession()
        void router.replace({
          name: 'login',
          query: { redirect: route.fullPath },
        })
        return
      }
      noteError.value = error.message || '文档不存在或无权访问'
    } else {
      noteError.value = '加载文档失败，请稍后重试'
    }
  } finally {
    if (seq === activeLoadSeq) {
      noteLoading.value = false
      draftLoading.value = false
    }
  }
}

/**
 * 处理 `/admin/notes` 索引路由，自动定位到指定专题或全站第一篇文档。
 *
 * @returns 异步定位与跳转完成后的 Promise
 */
async function handleIndexRoute(): Promise<void> {
  const list = await fetchTree()
  if (preferredSectionSlug.value) {
    const section = findTopSectionNode(list, preferredSectionSlug.value)
    if (section) {
      const firstInSection = findFirstDocSlug([section])
      if (firstInSection) {
        await router.replace(`/admin/notes/${encodeURIComponent(firstInSection)}`)
        return
      }
      note.value = null
      noteError.value = ''
      updateDocumentTitle()
      return
    }
  }
  const firstSlug = findFirstDocSlug(list)
  if (firstSlug) {
    await router.replace(`/admin/notes/${encodeURIComponent(firstSlug)}`)
  } else {
    note.value = null
    noteError.value = ''
    updateDocumentTitle()
  }
}

/**
 * 归一化更新草稿分类字段。
 *
 * @param value 选择器返回的原始分类值
 */
function handleDraftCategoryUpdate(value: string | null): void {
  draftCategory.value = normalizeCategory(value)
}

/**
 * 归一化更新草稿标签数组，超上限时给出提示。
 *
 * @param raw 选择器返回的原始标签数组
 */
function handleDraftTagsUpdate(raw: string[] | null): void {
  const list = raw ?? []
  const normalized = normalizeTags(list)
  if (list.length > MAX_NOTE_TAGS && normalized.length === MAX_NOTE_TAGS) {
    toastWarning(`每篇文章最多添加 ${MAX_NOTE_TAGS} 个标签`)
  }
  draftTags.value = normalized
}

/**
 * 在可视化块级模式与 Markdown 源码分栏模式间切换并持久化偏好。
 *
 * @param nextMode 目标编辑模式
 * @returns 异步完成切换与聚焦后的 Promise
 */
async function switchEditorMode(nextMode: EditorMode): Promise<void> {
  if (editorMode.value === nextMode) return
  editorMode.value = nextMode
  persistEditorModePreference(nextMode)
  if (note.value && !draftLoading.value) {
    await focusActiveEditor()
  }
}

/** 对草稿变更执行 1500ms 防抖调度以触发静默自动保存。 */
function scheduleAutoSave(): void {
  if (!note.value || draftLoading.value) return
  clearAutoSave()
  if (!isDirty.value) {
    saveState.value = 'saved'
    return
  }
  saveState.value = 'dirty'
  autoSaveTimer = window.setTimeout(() => {
    autoSaveTimer = null
    void saveDraftNow(true)
  }, 1500)
}

/**
 * 立即将当前草稿内容与元信息保存至后端，并同步刷新左侧目录树状态。
 *
 * @param silent 是否静默保存（自动保存或发布前保存时不弹成功提示）
 * @returns 保存成功或无变更时返回 true，失败返回 false
 */
async function saveDraftNow(silent = false): Promise<boolean> {
  const doc = note.value
  if (!doc || draftLoading.value) return true
  clearAutoSave()

  const normalizedCategory = normalizeCategory(draftCategory.value)
  const normalizedTags = normalizeTags(draftTags.value)
  const payload = {
    title: draftTitle.value.trim() || '未命名笔记',
    content: draftContent.value,
    visibility: draftVisibility.value,
    category: normalizedCategory,
    tags: normalizedTags,
  }

  if (
    payload.title === lastSavedSnapshot.value.title &&
    payload.content === lastSavedSnapshot.value.content &&
    payload.visibility === lastSavedSnapshot.value.visibility &&
    payload.category === lastSavedSnapshot.value.category &&
    areTagListsEqual(payload.tags, lastSavedSnapshot.value.tags)
  ) {
    saveState.value = 'saved'
    return true
  }

  saveState.value = 'saving'
  saveErrorMsg.value = ''
  try {
    const saved = await saveNoteDraft(doc.id, payload)
    const savedCategory = normalizeCategory(saved.category)
    const savedTags = normalizeTags(saved.tags)
    lastSavedSnapshot.value = {
      title: saved.title,
      content: saved.draftContent ?? '',
      visibility: saved.visibility,
      category: savedCategory,
      tags: [...savedTags],
    }
    draftTitle.value = saved.title
    draftVisibility.value = saved.visibility
    draftCategory.value = savedCategory
    draftTags.value = savedTags
    draftHasUnpublishedChanges.value = saved.hasUnpublishedChanges
    draftUpdatedAt.value = saved.updatedAt
    saveState.value = 'saved'

    if (note.value && note.value.id === doc.id) {
      note.value = {
        ...note.value,
        title: saved.title,
        visibility: saved.visibility,
        category: savedCategory,
        tags: [...savedTags],
        hasUnpublishedChanges: saved.hasUnpublishedChanges,
        wordCount: saved.wordCount,
        updatedAt: saved.updatedAt,
      }
      updateDocumentTitle()
    }
    void fetchTree()

    if (!silent) {
      toastSuccess('草稿已保存')
    }
    return true
  } catch (error: unknown) {
    saveState.value = 'error'
    saveErrorMsg.value = error instanceof ApiError ? error.message : '保存草稿失败'
    if (!silent) {
      toastError(saveErrorMsg.value)
    }
    return false
  }
}

watch(
  [draftTitle, draftContent, draftVisibility, draftCategory, draftTags],
  () => {
    if (note.value && !draftLoading.value) {
      scheduleAutoSave()
    }
  },
  { deep: true },
)

/** 在公开（PUBLIC）与私密（PRIVATE）之间切换当前草稿可见性。 */
function toggleVisibility(): void {
  draftVisibility.value = draftVisibility.value === 'PUBLIC' ? 'PRIVATE' : 'PUBLIC'
}

/** 清空变更说明并打开发布确认弹窗。 */
function openPublishModal(): void {
  publishChangeLog.value = ''
  publishModalOpen.value = true
}

/**
 * 确认发布当前草稿为新版本快照，发布前确保最新修改已落库并刷新目录树与分类候选。
 *
 * @returns 异步发布完成后的 Promise
 */
async function handleConfirmPublish(): Promise<void> {
  const doc = note.value
  if (!doc || publishing.value) return

  publishing.value = true
  try {
    if (isDirty.value) {
      const savedOk = await saveDraftNow(true)
      if (!savedOk) {
        toastError('发布前保存草稿失败，请先重试保存')
        return
      }
    }

    const result = await publishNote(doc.id, {
      ...(publishChangeLog.value.trim() ? { changeLog: publishChangeLog.value.trim() } : {}),
      visibility: draftVisibility.value,
      category: normalizeCategory(draftCategory.value),
      tags: normalizeTags(draftTags.value),
    })

    draftIsPublished.value = true
    draftVersionNo.value = result.versionNo
    draftHasUnpublishedChanges.value = false
    publishModalOpen.value = false
    toastSuccess(`已发布版本 v${result.versionNo}`)

    if (note.value && note.value.id === doc.id) {
      note.value = {
        ...note.value,
        isPublished: true,
        hasUnpublishedChanges: false,
        currentVersionNo: result.versionNo,
        wordCount: result.wordCount,
        excerpt: result.excerpt,
        lastPublishedAt: result.lastPublishedAt,
      }
    }

    await Promise.all([fetchTree(), loadTaxonomies()])
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '发布失败，请稍后重试')
  } finally {
    publishing.value = false
  }
}

/**
 * 同步放弃未发布草稿还原后的最新状态到编辑器与目录树。
 *
 * @param restoredDraft 后端返回的还原后草稿对象
 */
function applyDiscardedDraftResult(restoredDraft: NoteDraft): void {
  clearAutoSave()
  applyDraftState(restoredDraft)
  if (note.value && note.value.id === restoredDraft.id) {
    note.value = {
      ...note.value,
      title: restoredDraft.title,
      hasUnpublishedChanges: false,
      updatedAt: restoredDraft.updatedAt,
    }
  }
  void fetchTree()
}

/**
 * 弹出二次确认框并放弃当前文档未发布的草稿修改，还原为当前已发布版本。
 */
function confirmDiscardCurrentDraft(): void {
  const doc = note.value
  if (!doc || !draftIsPublished.value || discardingDraft.value) return

  const verText = draftVersionNo.value > 0 ? ` v${draftVersionNo.value}` : ''
  dialog.warning({
    title: '还原未发布的草稿？',
    content: `将丢弃当前所有尚未发布的草稿修改，还原为线上已发布版本${verText}，并清除未发布标记，此操作不可撤销。`,
    positiveText: '确认还原',
    negativeText: '取消',
    onPositiveClick: async () => {
      discardingDraft.value = true
      try {
        clearAutoSave()
        const restored = await discardNoteDraft(doc.id)
        applyDiscardedDraftResult(restored)
        toastSuccess(`已还原为已发布版本${verText}`)
      } catch (error: unknown) {
        toastError(error instanceof ApiError ? error.message : '还原草稿失败，请稍后重试')
      } finally {
        discardingDraft.value = false
      }
    },
  })
}

/**
 * 处理历史版本回滚至草稿后的回调，同步编辑器内容与目录树状态。
 *
 * @param restoredDraft 回滚后后端返回的最新草稿对象
 */
function handleVersionRestored(restoredDraft: NoteDraft): void {
  clearAutoSave()
  applyDraftState(restoredDraft)
  if (note.value && note.value.id === restoredDraft.id) {
    note.value = {
      ...note.value,
      hasUnpublishedChanges: restoredDraft.hasUnpublishedChanges,
      updatedAt: restoredDraft.updatedAt,
    }
  }
  void fetchTree()
}

/**
 * 在源码分栏模式下将编辑器顶部行号同步给右侧实时预览面板滚动定位。
 *
 * @param line 编辑器当前顶部对应的 1-indexed 源码行号
 */
function handleEditorScrollLine(line: number): void {
  if (editorViewMode.value === 'split') {
    previewRef.value?.scrollToLine(line)
  }
}

// ---------- 目录树交互 ----------
/**
 * 处理左侧目录树文档点击事件并在管理台路由内切换编辑文档。
 *
 * @param node 被点击的目录节点
 * @returns 路由导航完成后的 Promise
 */
async function handleSelectNode(node: NoteTreeNode): Promise<void> {
  if (node.nodeType !== 'DOC' || !node.slug) return
  mobileTreeOpen.value = false
  if (node.slug === currentSlug.value) return
  await router.push(`/admin/notes/${encodeURIComponent(node.slug)}`)
}

/**
 * 处理目录树顶层专题切换事件，定位至该专题首篇文档或空专题占位视图。
 *
 * @param section 被选中的一级专题
 * @returns 路由导航完成后的 Promise
 */
async function handleSelectSection(section: TopSectionItem): Promise<void> {
  mobileTreeOpen.value = false
  if (section.firstDocSlug) {
    if (section.firstDocSlug === currentSlug.value) return
    await router.push(`/admin/notes/${encodeURIComponent(section.firstDocSlug)}`)
    return
  }
  await router.push({ path: '/admin/notes', query: { section: section.slug } })
}

/**
 * 在拖拽重排完成后更新本地目录树与站点顶栏专题缓存。
 *
 * @param nextNodes 后端返回的最新完整目录树
 */
function handleTreeUpdated(nextNodes: NoteTreeNode[]): void {
  treeNodes.value = nextNodes
  siteStore.setTopSectionsFromTree(nextNodes)
}

/**
 * 在目录树新建或导入文档节点成功后刷新树并切换至新文档编辑。
 *
 * @param created 新建成功的目录节点
 * @returns 异步刷新与跳转完成后的 Promise
 */
async function handleNodeCreated(created: NoteTreeNode): Promise<void> {
  await fetchTree()
  if (created.nodeType === 'DOC' && created.slug) {
    mobileTreeOpen.value = false
    await router.push({
      path: `/admin/notes/${encodeURIComponent(created.slug)}`,
      query: { _r: String(Date.now()) },
    })
  }
}

/**
 * 在目录树修改节点属性后刷新目录树，若影响当前文档则同步编辑器元数据与路由 Slug。
 *
 * @param updated 更新后的目录节点
 * @returns 异步同步完成后的 Promise
 */
async function handleNodeUpdated(updated: NoteTreeNode): Promise<void> {
  await fetchTree()
  if (note.value && note.value.id === updated.id) {
    const nextCategory = normalizeCategory(updated.category)
    const nextTags = normalizeTags(updated.tags)
    note.value = {
      ...note.value,
      title: updated.title,
      visibility: updated.visibility,
      slug: updated.slug,
      category: nextCategory,
      tags: [...nextTags],
    }
    draftTitle.value = updated.title
    draftVisibility.value = updated.visibility
    draftCategory.value = nextCategory
    draftTags.value = [...nextTags]
    lastSavedSnapshot.value = {
      ...lastSavedSnapshot.value,
      title: updated.title,
      visibility: updated.visibility,
      category: nextCategory,
      tags: [...nextTags],
    }
    updateDocumentTitle()
    void loadTaxonomies()
    if (updated.slug && updated.slug !== currentSlug.value) {
      await router.replace({
        path: `/admin/notes/${encodeURIComponent(updated.slug)}`,
      })
    }
  }
}

/**
 * 在目录树删除节点后刷新目录树，若当前文档位于被删除子树内则跳转回索引路由。
 *
 * @param deleted 被移入回收站的目录节点
 * @returns 异步处理完成后的 Promise
 */
async function handleNodeDeleted(deleted: NoteTreeNode): Promise<void> {
  const activeId = note.value?.id
  const currentInSubtree =
    activeId !== undefined
      ? (() => {
          const found = findNodeById(treeNodes.value, deleted.id)
          return found ? isSelfOrDescendant(found, activeId) : deleted.id === activeId
        })()
      : false

  await fetchTree()
  if (currentInSubtree) {
    clearAutoSave()
    note.value = null
    await router.replace('/admin/notes')
    await handleIndexRoute()
  }
}

/**
 * 处理左侧目录树还原某篇文档未发布草稿后的回调，刷新树并同步当前打开文档状态。
 *
 * @param payload 目录树抛出的被还原节点与最新草稿对象
 */
function handleSidebarDraftDiscarded(payload: { node: NoteTreeNode; draft: NoteDraft }): void {
  if (note.value && note.value.id === payload.node.id) {
    applyDiscardedDraftResult(payload.draft)
    return
  }
  void fetchTree()
}

/**
 * 在空目录或空专题下创建第一篇公开笔记并进入编辑。
 *
 * @param parentId 所属父节点 ID，默认创建至根目录
 * @returns 异步创建与跳转完成后的 Promise
 */
async function handleCreateFirstNote(parentId = ROOT_PARENT_ID): Promise<void> {
  if (creatingFirst.value) return
  creatingFirst.value = true
  try {
    const created = await createNoteNode({
      ...(parentId !== ROOT_PARENT_ID ? { parentId } : {}),
      nodeType: 'DOC',
      title: '未命名笔记',
      visibility: 'PUBLIC',
    })
    toastSuccess('已创建新笔记')
    await fetchTree()
    await router.push({
      path: `/admin/notes/${encodeURIComponent(created.slug)}`,
      query: { _r: String(Date.now()) },
    })
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '新建笔记失败')
  } finally {
    creatingFirst.value = false
  }
}

// ---------- 未保存离开守卫 ----------
/**
 * 在离开当前编辑文档前弹出确认弹窗，提供先保存再离开或取消跳转的选项。
 *
 * @returns 允许继续跳转时解析为 true，否则解析为 false
 */
function confirmDiscardUnsaved(): Promise<boolean> {
  return new Promise((resolve) => {
    dialog.warning({
      title: '有未保存的草稿修改',
      content: '离开当前编辑页面将丢失尚未保存的修改，是否先自动保存后再离开？',
      positiveText: '保存并离开',
      negativeText: '取消离开',
      onPositiveClick: async () => {
        const ok = await saveDraftNow(true)
        if (!ok) {
          toastWarning('草稿保存失败，已取消跳转')
          resolve(false)
          return
        }
        clearAutoSave()
        resolve(true)
      },
      onNegativeClick: () => resolve(false),
      onMaskClick: () => resolve(false),
      onClose: () => resolve(false),
    })
  })
}

/**
 * 监听浏览器刷新或关闭事件，存在未保存草稿时触发原生离开提示。
 *
 * @param event 浏览器 beforeunload 事件对象
 */
function handleBeforeUnload(event: BeforeUnloadEvent): void {
  if (isDirty.value) {
    event.preventDefault()
    event.returnValue = ''
  }
}

onBeforeRouteLeave(async () => {
  if (isDirty.value) {
    return confirmDiscardUnsaved()
  }
  clearAutoSave()
  return true
})

onBeforeRouteUpdate(async (to, from) => {
  if (to.params.slug !== from.params.slug && isDirty.value) {
    return confirmDiscardUnsaved()
  }
  if (to.params.slug !== from.params.slug) {
    clearAutoSave()
  }
  return true
})

watch(
  [() => route.params.slug, () => route.query._r, () => route.query.section],
  async ([slug], prev) => {
    const slugStr = typeof slug === 'string' ? slug : ''
    const refreshChanged = Boolean(prev && route.query._r !== undefined)
    if (!slugStr) {
      await handleIndexRoute()
      return
    }
    if (!treeLoadedOnce.value || refreshChanged) {
      await fetchTree()
    }
    await loadDocForEdit(slugStr)
  },
)

watch(
  () => siteStore.site.title,
  () => updateDocumentTitle(),
)

onMounted(async () => {
  window.addEventListener('beforeunload', handleBeforeUnload)
  await siteStore.fetchSiteInfo()
  if (currentSlug.value) {
    await Promise.all([fetchTree(), loadDocForEdit(currentSlug.value)])
  } else {
    await handleIndexRoute()
  }
})

onBeforeUnmount(() => {
  clearAutoSave()
  window.removeEventListener('beforeunload', handleBeforeUnload)
})
</script>

<template>
  <AdminLayout full-height>
    <div class="anv-workspace">
      <!-- 左侧常驻目录树管理面板（桌面端） -->
      <aside
        class="anv-tree-pane hidden md:flex"
        :class="{ 'is-collapsed': sidebarCollapsed }"
        aria-label="文档目录管理"
      >
        <div class="anv-tree-scroll">
          <NoteSidebarTree
            :nodes="treeNodes"
            :active-slug="currentSlug"
            :preferred-section-slug="preferredSectionSlug"
            owner-mode
            :loading="treeLoading"
            @select-node="handleSelectNode"
            @select-section="handleSelectSection"
            @tree-updated="handleTreeUpdated"
            @node-created="handleNodeCreated"
            @node-updated="handleNodeUpdated"
            @node-deleted="handleNodeDeleted"
            @draft-discarded="handleSidebarDraftDiscarded"
            @request-refresh="fetchTree"
          />
        </div>
      </aside>

      <!-- 右侧主编辑工作区 -->
      <section class="anv-editor-stage">
        <!-- 文档加载中 -->
        <div v-if="noteLoading && !note" class="flex flex-1 items-center justify-center bg-canvas">
          <Loader2 :size="24" class="animate-spin text-accent" />
        </div>

        <!-- 错误态 -->
        <div
          v-else-if="noteError"
          class="flex flex-1 flex-col items-center justify-center px-6 text-center"
        >
          <span class="inline-flex h-12 w-12 items-center justify-center rounded-card bg-muted text-ink-faint">
            <FileText :size="20" />
          </span>
          <h1 class="mt-4 text-[17px] font-semibold text-ink-primary">无法加载该文档</h1>
          <p class="mt-1.5 max-w-[380px] text-[13px] text-ink-muted">{{ noteError }}</p>
          <NButton size="small" secondary class="mt-5" @click="handleIndexRoute">
            返回文档列表
          </NButton>
        </div>

        <!-- 空状态（无任何文档或选中空专题） -->
        <div
          v-else-if="!note"
          class="flex flex-1 flex-col items-center justify-center px-6 text-center"
        >
          <span class="inline-flex h-12 w-12 items-center justify-center rounded-card bg-muted text-ink-faint">
            <Folder v-if="activeEmptySection" :size="22" />
            <FileText v-else :size="22" />
          </span>
          <h1 class="mt-4 text-[17px] font-semibold text-ink-primary">
            {{ activeEmptySection ? `「${activeEmptySection.title}」暂无文档` : '还没有任何笔记' }}
          </h1>
          <p class="mt-1.5 max-w-[380px] text-[13px] text-ink-muted">
            {{
              activeEmptySection
                ? '可以在左侧目录栏新建文档、子分组或导入 .md 文件，也可以直接点击下方新建文档。'
                : '点击下方按钮创建第一篇笔记，或在左侧目录栏导入本地 .md 文件。'
            }}
          </p>
          <div class="mt-6 flex items-center gap-2.5">
            <button
              type="button"
              class="inline-flex h-9 items-center gap-1.5 rounded-control border border-line bg-elevated px-3.5 text-[13px] font-medium text-ink-secondary md:hidden"
              @click="mobileTreeOpen = true"
            >
              <FolderTree :size="14" />
              打开目录
            </button>
            <button
              type="button"
              :disabled="creatingFirst"
              class="inline-flex h-9 items-center gap-1.5 rounded-control bg-accent px-4 text-[13px] font-medium text-[var(--zg-text-on-accent)] cursor-pointer transition-colors hover:bg-accent-hover disabled:opacity-50"
              @click="handleCreateFirstNote(activeEmptySection ? activeEmptySection.id : ROOT_PARENT_ID)"
            >
              <FilePlus2 :size="15" />
              {{ activeEmptySection ? '在该专题新建文档' : '新建第一篇笔记' }}
            </button>
          </div>
        </div>

        <!-- 编辑主工作台 -->
        <div v-else class="anv-editor-shell">
          <!-- 顶部编辑操作条 -->
          <div class="anv-editor-bar">
            <div class="flex min-w-0 flex-1 items-center gap-1.5 sm:gap-2">
              <!-- 移动端目录抽屉按钮 -->
              <button
                type="button"
                class="anv-bar-icon-btn md:hidden"
                title="打开文档目录"
                aria-label="打开文档目录"
                @click="mobileTreeOpen = true"
              >
                <FolderTree :size="15" />
              </button>

              <!-- 桌面端折叠目录按钮 -->
              <button
                type="button"
                class="anv-bar-icon-btn hidden md:inline-flex"
                :title="sidebarCollapsed ? '展开目录树' : '收起目录树'"
                @click="sidebarCollapsed = !sidebarCollapsed"
              >
                <PanelLeftOpen v-if="sidebarCollapsed" :size="15.5" />
                <PanelLeftClose v-else :size="15.5" />
              </button>

              <input
                v-model="draftTitle"
                type="text"
                class="anv-title-input"
                placeholder="输入文章标题…"
                maxlength="120"
              />

              <button
                type="button"
                class="anv-vis-btn"
                :class="draftVisibility === 'PRIVATE' ? 'is-private' : 'is-public'"
                :title="draftVisibility === 'PRIVATE' ? '当前私密，点击改为公开' : '当前公开，点击改为私密'"
                @click="toggleVisibility"
              >
                <Lock v-if="draftVisibility === 'PRIVATE'" :size="12" />
                <Globe v-else :size="12" />
                <span class="hidden sm:inline">{{ draftVisibility === 'PRIVATE' ? '私密' : '公开' }}</span>
              </button>

              <!-- 发布状态徽标 -->
              <span
                v-if="!draftIsPublished"
                class="hidden rounded-full bg-muted px-2 py-0.5 text-[11px] font-medium text-ink-muted xl:inline-flex"
              >
                未发布
              </span>
              <span
                v-else-if="draftHasUnpublishedChanges"
                class="hidden rounded-full border border-[var(--zg-callout-warning-border)] bg-[var(--zg-callout-warning-bg)] px-2 py-0.5 text-[11px] font-medium text-[var(--zg-callout-warning-title)] xl:inline-flex"
                :title="`线上版本 v${draftVersionNo}，草稿包含未发布改动`"
              >
                有未发布改动
              </span>

              <!-- 草稿自动保存状态 -->
              <span class="anv-save-badge" :class="`is-${saveState}`" :title="saveErrorMsg || undefined">
                <Loader2 v-if="saveState === 'saving'" :size="11.5" class="animate-spin" />
                <Check v-else-if="saveState === 'saved' && !isDirty" :size="11.5" />
                <span class="hidden lg:inline">{{ saveStatusLabel }}</span>
              </span>
            </div>

            <div class="flex shrink-0 items-center gap-1 sm:gap-1.5">
              <!-- 编辑模式切换：可视化 / 源码 -->
              <div
                class="inline-flex items-center rounded-md border border-line bg-subtle p-0.5"
                role="group"
                aria-label="编辑模式切换"
              >
                <button
                  type="button"
                  class="anv-editor-mode-btn"
                  :class="{ 'is-active': editorMode === 'visual' }"
                  :aria-pressed="editorMode === 'visual'"
                  title="可视化块级编辑"
                  aria-label="可视化编辑模式"
                  @click="switchEditorMode('visual')"
                >
                  <LayoutTemplate :size="13" />
                  <span class="hidden sm:inline">可视化</span>
                </button>
                <button
                  type="button"
                  class="anv-editor-mode-btn"
                  :class="{ 'is-active': editorMode === 'source' }"
                  :aria-pressed="editorMode === 'source'"
                  title="Markdown 源码分栏编辑"
                  aria-label="源码编辑模式"
                  @click="switchEditorMode('source')"
                >
                  <Code2 :size="13" />
                  <span class="hidden sm:inline">源码</span>
                </button>
              </div>

              <!-- 源码模式视图切换：纯编辑 / 分栏 / 预览 -->
              <div
                v-if="editorMode === 'source'"
                class="hidden items-center rounded-md border border-line bg-subtle p-0.5 md:inline-flex"
              >
                <button
                  type="button"
                  class="anv-mode-btn"
                  :class="{ 'is-active': editorViewMode === 'edit' }"
                  title="纯编辑"
                  @click="editorViewMode = 'edit'"
                >
                  <SquarePen :size="13.5" />
                </button>
                <button
                  type="button"
                  class="anv-mode-btn"
                  :class="{ 'is-active': editorViewMode === 'split' }"
                  title="分栏对照"
                  @click="editorViewMode = 'split'"
                >
                  <Columns2 :size="13.5" />
                </button>
                <button
                  type="button"
                  class="anv-mode-btn"
                  :class="{ 'is-active': editorViewMode === 'preview' }"
                  title="纯预览"
                  @click="editorViewMode = 'preview'"
                >
                  <Eye :size="13.5" />
                </button>
              </div>

              <button
                v-if="canDiscardDraft"
                type="button"
                class="anv-bar-icon-btn is-warn"
                :title="`放弃未发布草稿，还原为已发布版本${draftVersionNo > 0 ? ` v${draftVersionNo}` : ''}`"
                aria-label="还原未发布草稿"
                :disabled="discardingDraft"
                @click="confirmDiscardCurrentDraft"
              >
                <RotateCcw :size="14" />
              </button>

              <button
                type="button"
                class="anv-bar-icon-btn"
                title="立即保存草稿 (Ctrl+S)"
                aria-label="立即保存草稿"
                :disabled="saveState === 'saving'"
                @click="saveDraftNow(false)"
              >
                <Save :size="14.5" />
              </button>

              <button
                type="button"
                class="anv-bar-icon-btn"
                title="发布历史版本"
                aria-label="发布历史版本"
                @click="historyOpen = true"
              >
                <History :size="14.5" />
              </button>

              <RouterLink
                v-if="note.slug"
                :to="`/notes/${encodeURIComponent(note.slug)}`"
                target="_blank"
                rel="noopener noreferrer"
                class="anv-bar-icon-btn"
                title="在新标签页查看门户阅读页"
                aria-label="前台查看"
              >
                <ExternalLink :size="14" />
              </RouterLink>

              <NButton
                size="small"
                type="primary"
                :loading="publishing"
                @click="openPublishModal"
              >
                <template #icon><Send :size="13" /></template>
                发布
              </NButton>
            </div>
          </div>

          <!-- 分类与标签元信息栏 -->
          <div v-if="!draftLoading" class="anv-editor-meta-bar">
            <div class="anv-meta-field anv-meta-category">
              <span class="anv-meta-label">
                <Folder :size="12.5" class="text-ink-faint" />
                分类
              </span>
              <NSelect
                :value="selectedCategory"
                :options="categoryOptions"
                size="small"
                filterable
                tag
                clearable
                placeholder="选择或输入分类"
                @update:value="handleDraftCategoryUpdate"
              />
            </div>

            <div class="anv-meta-field anv-meta-tags">
              <span class="anv-meta-label">
                <Tag :size="12.5" class="text-ink-faint" />
                标签
              </span>
              <NSelect
                :value="draftTags"
                :options="tagOptions"
                size="small"
                multiple
                filterable
                tag
                :max-tag-count="6"
                placeholder="输入回车添加标签（最多 10 个）"
                @update:value="handleDraftTagsUpdate"
              />
              <span class="shrink-0 font-mono text-[10.5px] text-ink-faint">
                {{ draftTags.length }}/{{ MAX_NOTE_TAGS }}
              </span>
            </div>
          </div>

          <!-- 编辑主体区 -->
          <div v-if="draftLoading" class="flex flex-1 items-center justify-center bg-canvas">
            <Loader2 :size="22" class="animate-spin text-accent" />
          </div>

          <div
            v-else-if="editorMode === 'visual'"
            class="anv-visual-pane min-h-0 flex-1 overflow-hidden"
          >
            <VisualMarkdownEditor
              ref="visualEditorRef"
              v-model="draftContent"
              @save="saveDraftNow(false)"
            />
          </div>

          <div
            v-else
            class="anv-editor-panes"
            :class="`is-${editorViewMode}`"
          >
            <div
              v-show="editorViewMode === 'edit' || editorViewMode === 'split'"
              class="min-h-0 min-w-0 overflow-hidden"
              :class="{ 'border-r border-line-subtle': editorViewMode === 'split' }"
            >
              <MarkdownEditor
                ref="editorRef"
                v-model="draftContent"
                @save="saveDraftNow(false)"
                @scroll-line="handleEditorScrollLine"
              />
            </div>

            <div
              v-show="editorViewMode === 'preview' || editorViewMode === 'split'"
              class="min-h-0 min-w-0 overflow-hidden"
            >
              <MarkdownPreview
                ref="previewRef"
                :markdown="draftContent"
              />
            </div>
          </div>
        </div>
      </section>
    </div>

    <!-- 移动端目录树抽屉 -->
    <Teleport to="body">
      <Transition name="anv-drawer">
        <div
          v-if="mobileTreeOpen"
          class="anv-drawer-backdrop md:hidden"
          role="dialog"
          aria-modal="true"
          aria-label="文档目录管理"
          @click.self="mobileTreeOpen = false"
        >
          <aside class="anv-drawer-panel">
            <div class="anv-drawer-head">
              <span class="text-[13px] font-semibold text-ink-primary">文档目录</span>
              <button
                type="button"
                class="anv-bar-icon-btn"
                aria-label="关闭目录"
                @click="mobileTreeOpen = false"
              >
                <X :size="15" />
              </button>
            </div>
            <div class="anv-tree-scroll">
              <NoteSidebarTree
                :nodes="treeNodes"
                :active-slug="currentSlug"
                :preferred-section-slug="preferredSectionSlug"
                owner-mode
                :loading="treeLoading"
                @select-node="handleSelectNode"
                @select-section="handleSelectSection"
                @tree-updated="handleTreeUpdated"
                @node-created="handleNodeCreated"
                @node-updated="handleNodeUpdated"
                @node-deleted="handleNodeDeleted"
                @draft-discarded="handleSidebarDraftDiscarded"
                @request-refresh="fetchTree"
              />
            </div>
          </aside>
        </div>
      </Transition>
    </Teleport>

    <!-- 历史版本 Diff 与回滚抽屉 -->
    <VersionHistoryDrawer
      v-if="note"
      v-model:show="historyOpen"
      :doc-id="note.id"
      :current-draft-content="draftContent"
      :current-draft-title="draftTitle"
      :current-version-no="draftVersionNo"
      :has-unpublished-changes="canDiscardDraft"
      @restored="handleVersionRestored"
      @discarded="applyDiscardedDraftResult"
    />

    <!-- 发布备注弹窗 -->
    <NModal
      v-model:show="publishModalOpen"
      preset="card"
      title="发布笔记"
      style="width: 420px; max-width: 92vw"
      :mask-closable="!publishing"
      :closable="!publishing"
    >
      <div class="space-y-4">
        <p class="text-[13px] leading-[1.6] text-ink-secondary">
          将当前草稿发布为新版本快照（保留最近 50 版历史），可见性设为
          <strong class="text-ink-primary">{{ draftVisibility === 'PRIVATE' ? '私密（仅管理员）' : '公开' }}</strong>。
        </p>

        <div
          v-if="draftCategory || draftTags.length > 0"
          class="flex flex-wrap items-center gap-1.5 rounded-control border border-line-subtle bg-subtle px-3 py-2 text-[12px]"
        >
          <span
            v-if="draftCategory"
            class="anv-cat-pill"
            :style="getHueStyle(draftCategory)"
          >
            <Layers :size="11" />
            {{ draftCategory }}
          </span>
          <span
            v-for="tag in draftTags"
            :key="`pub-tag-${tag}`"
            class="anv-tag-pill"
            :style="getHueStyle(tag)"
          >
            <span class="opacity-65">#</span>{{ tag }}
          </span>
        </div>

        <div>
          <label class="mb-1.5 block text-[12.5px] font-medium text-ink-secondary">
            变更说明（可选）
          </label>
          <NInput
            v-model:value="publishChangeLog"
            type="textarea"
            :rows="3"
            maxlength="200"
            show-count
            placeholder="例如：补充生产环境排障步骤与 Mermaid 架构图"
            :disabled="publishing"
          />
        </div>

        <p v-if="draftUpdatedAt" class="font-mono text-[11px] text-ink-faint">
          草稿最后更新：{{ formatDateTime(draftUpdatedAt) }}
        </p>
      </div>

      <template #footer>
        <div class="flex justify-end gap-2">
          <NButton :disabled="publishing" @click="publishModalOpen = false">取消</NButton>
          <NButton type="primary" :loading="publishing" @click="handleConfirmPublish">
            确认发布
          </NButton>
        </div>
      </template>
    </NModal>
  </AdminLayout>
</template>

<style scoped>
.anv-workspace {
  display: flex;
  flex: 1;
  min-height: 0;
  width: 100%;
  overflow: hidden;
}

.anv-tree-pane {
  width: 276px;
  flex-shrink: 0;
  flex-direction: column;
  border-right: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  overflow: hidden;
}

.anv-tree-pane.is-collapsed {
  display: none !important;
}

.anv-tree-scroll {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 14px 12px 28px;
}

.anv-editor-stage {
  display: flex;
  flex: 1;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
  background-color: var(--zg-bg-canvas);
}

.anv-editor-shell {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.anv-editor-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  height: 50px;
  padding: 0 10px;
  border-bottom: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-canvas);
  flex-shrink: 0;
}

@media (min-width: 640px) {
  .anv-editor-bar {
    gap: 10px;
    padding: 0 14px;
  }
}

.anv-bar-icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 6px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--zg-text-secondary);
  cursor: pointer;
  flex-shrink: 0;
  transition: background-color 120ms var(--zg-ease), color 120ms var(--zg-ease),
    border-color 120ms var(--zg-ease);
}

.anv-bar-icon-btn:hover:not(:disabled) {
  background-color: var(--zg-bg-hover);
  border-color: var(--zg-border-default);
  color: var(--zg-text-primary);
}

.anv-bar-icon-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.anv-bar-icon-btn.is-warn:hover:not(:disabled) {
  background-color: var(--zg-status-warn-bg);
  border-color: var(--zg-callout-warning-border);
  color: var(--zg-status-warn);
}

.anv-title-input {
  flex: 1;
  min-width: 72px;
  max-width: 420px;
  height: 32px;
  padding: 0 8px;
  border: 1px solid transparent;
  border-radius: 6px;
  background: transparent;
  color: var(--zg-text-primary);
  font-size: 14.5px;
  font-weight: 620;
  outline: none;
  transition: border-color 130ms var(--zg-ease), background-color 130ms var(--zg-ease);
}

.anv-title-input:hover {
  background-color: var(--zg-bg-subtle);
}

.anv-title-input:focus {
  background-color: var(--zg-bg-elevated);
  border-color: var(--zg-accent-border);
}

.anv-vis-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 26px;
  padding: 0 8px;
  border-radius: 999px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-secondary);
  font-size: 11.5px;
  font-weight: 550;
  cursor: pointer;
  flex-shrink: 0;
  transition: background-color 130ms var(--zg-ease), border-color 130ms var(--zg-ease);
}

.anv-vis-btn.is-private {
  border-color: var(--zg-callout-warning-border);
  background-color: var(--zg-callout-warning-bg);
  color: var(--zg-callout-warning-title);
}

.anv-save-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11.5px;
  color: var(--zg-text-faint);
  white-space: nowrap;
  flex-shrink: 0;
}

.anv-save-badge.is-saved {
  color: var(--zg-status-ok);
}

.anv-save-badge.is-dirty,
.anv-save-badge.is-saving {
  color: var(--zg-text-muted);
}

.anv-save-badge.is-error {
  color: var(--zg-status-err);
}

.anv-editor-mode-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 24px;
  padding: 0 7px;
  border: 0;
  border-radius: 5px;
  background: transparent;
  color: var(--zg-text-muted);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  transition: background-color 120ms var(--zg-ease), color 120ms var(--zg-ease);
}

.anv-editor-mode-btn:hover {
  color: var(--zg-text-primary);
}

.anv-editor-mode-btn.is-active {
  background-color: var(--zg-bg-elevated);
  color: var(--zg-accent-text);
  box-shadow: var(--zg-shadow-soft);
}

.anv-mode-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 24px;
  border: 0;
  border-radius: 5px;
  background: transparent;
  color: var(--zg-text-muted);
  cursor: pointer;
  transition: background-color 120ms var(--zg-ease), color 120ms var(--zg-ease);
}

.anv-mode-btn.is-active {
  background-color: var(--zg-bg-elevated);
  color: var(--zg-accent-text);
  box-shadow: var(--zg-shadow-soft);
}

.anv-editor-meta-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 14px;
  padding: 8px 14px;
  border-bottom: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-subtle);
  flex-shrink: 0;
}

.anv-meta-field {
  display: flex;
  align-items: center;
  gap: 7px;
  min-width: 0;
}

.anv-meta-category {
  width: 210px;
  max-width: 100%;
  flex-shrink: 0;
}

.anv-meta-tags {
  flex: 1;
  min-width: 220px;
}

.anv-meta-label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  flex-shrink: 0;
  font-size: 12px;
  font-weight: 500;
  color: var(--zg-text-muted);
}

.anv-visual-pane {
  display: flex;
  flex-direction: column;
  padding: 10px 12px 12px;
  background-color: var(--zg-bg-subtle);
}

.anv-editor-panes {
  display: grid;
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.anv-editor-panes.is-edit,
.anv-editor-panes.is-preview {
  grid-template-columns: minmax(0, 1fr);
}

.anv-editor-panes.is-split {
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
}

@media (max-width: 960px) {
  .anv-editor-panes.is-split {
    grid-template-columns: minmax(0, 1fr);
  }
}

.anv-cat-pill,
.anv-tag-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 22px;
  padding: 0 8px;
  border-radius: 6px;
  border: 1px solid var(--zg-item-border, var(--zg-accent-border));
  background-color: var(--zg-item-bg, var(--zg-accent-soft));
  color: var(--zg-item-text, var(--zg-accent-text));
  font-size: 11px;
  font-weight: 550;
}

.anv-tag-pill {
  border-radius: 999px;
}

/* 移动端目录抽屉 */
.anv-drawer-backdrop {
  position: fixed;
  inset: 0;
  z-index: 95;
  background-color: var(--zg-overlay-bg);
  backdrop-filter: blur(4px);
}

.anv-drawer-panel {
  position: absolute;
  top: 0;
  bottom: 0;
  left: 0;
  width: min(304px, 84vw);
  display: flex;
  flex-direction: column;
  background-color: var(--zg-bg-elevated);
  border-right: 1px solid var(--zg-border-default);
  box-shadow: var(--zg-shadow-popover);
}

.anv-drawer-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 52px;
  padding: 0 14px;
  border-bottom: 1px solid var(--zg-border-subtle);
  flex-shrink: 0;
}

.anv-drawer-enter-active,
.anv-drawer-leave-active {
  transition: opacity 180ms var(--zg-ease);
}

.anv-drawer-enter-from,
.anv-drawer-leave-to {
  opacity: 0;
}
</style>
