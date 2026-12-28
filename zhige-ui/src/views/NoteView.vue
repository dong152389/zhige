<script setup lang="ts">
/**
 * 笔记阅读与原地编辑主视图组件。
 * 在三栏骨架内整合左侧目录树、右侧大纲与阅读进度上报；站长登录后可原地进入「可视化（Tiptap v3）/ 源码（CodeMirror 6 分栏）」双模编辑器，执行 1500ms 防抖保存草稿、发布快照及对比回滚历史版本。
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
  ArrowLeft,
  Calendar,
  Check,
  ChevronRight,
  Clock,
  Code2,
  Columns2,
  Eye,
  FilePlus2,
  FileText,
  Folder,
  Globe,
  History,
  Layers,
  LayoutTemplate,
  Loader2,
  Lock,
  PanelLeftClose,
  PanelLeftOpen,
  Pencil,
  Save,
  Send,
  SquarePen,
  Tag,
} from 'lucide-vue-next'
import { ApiError } from '@/api/http'
import {
  createNoteNode,
  getNoteBySlug,
  getNoteDraft,
  getNoteTaxonomies,
  getNoteTree,
  publishNote,
  saveNoteDraft,
} from '@/api/notes'
import { upsertReadProgress } from '@/api/progress'
import MarkdownEditor from '@/components/editor/MarkdownEditor.vue'
import MarkdownPreview from '@/components/editor/MarkdownPreview.vue'
import VisualMarkdownEditor from '@/components/editor/VisualMarkdownEditor.vue'
import VersionHistoryDrawer from '@/components/editor/VersionHistoryDrawer.vue'
import NotePrevNext from '@/components/notes/NotePrevNext.vue'
import NoteSidebarTree from '@/components/notes/NoteSidebarTree.vue'
import NoteToc from '@/components/notes/NoteToc.vue'
import NoteLayout from '@/layouts/NoteLayout.vue'
import { useAuthStore } from '@/stores/auth'
import { useSiteStore } from '@/stores/site'
import type { TocItem } from '@/types/doc'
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
import {
  estimateReadMinutes,
  formatDate,
  formatDateTime,
  formatWordCount,
} from '@/utils/format'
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
 * 将站长当前选择的编辑模式偏好安全持久化至 localStorage。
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

const note = ref<NoteDetail | null>(null)
const noteLoading = ref(false)
const noteError = ref('')
const noteErrorStatus = ref<number | null>(null)

const tocItems = ref<TocItem[]>([])
const activeHeadingId = ref('')
const articleContainerRef = ref<HTMLElement | null>(null)

// 原地编辑态状态
const isEditing = ref(false)
const sidebarCollapsed = ref(false)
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
const publishModalOpen = ref(false)
const publishChangeLog = ref('')
const publishing = ref(false)
const creatingFirst = ref(false)

let autoSaveTimer: number | null = null
let activeLoadSeq = 0

let initialProgressTimer: number | null = null
let scrollProgressTimer: number | null = null
let trackedDocId: string | null = null
let maxReportedPercent = -1
let lastReportedHeadingId = ''
let lastScrolledHashKey = ''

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

const ownerMode = computed(() => authStore.isAuthenticated)

const isDirty = computed(
  () =>
    isEditing.value &&
    (draftTitle.value !== lastSavedSnapshot.value.title ||
      draftContent.value !== lastSavedSnapshot.value.content ||
      draftVisibility.value !== lastSavedSnapshot.value.visibility ||
      normalizeCategory(draftCategory.value) !== lastSavedSnapshot.value.category ||
      !areTagListsEqual(normalizeTags(draftTags.value), lastSavedSnapshot.value.tags)),
)

const saveStatusLabel = computed(() => {
  if (saveState.value === 'saving') return '保存中…'
  if (saveState.value === 'error') return '保存失败'
  if (saveState.value === 'dirty' || isDirty.value) return '未保存'
  return '已保存'
})

const canEditCurrent = computed(() => ownerMode.value && Boolean(note.value))

const displayedToc = computed<TocItem[]>(() => {
  if (tocItems.value.length > 0) return tocItems.value
  return note.value?.toc ?? []
})

const activeArticleEl = computed<HTMLElement | null>(() => articleContainerRef.value)

/** 清理草稿自动保存防抖定时器。 */
function clearAutoSave(): void {
  if (autoSaveTimer !== null) {
    window.clearTimeout(autoSaveTimer)
    autoSaveTimer = null
  }
}

/** 清理阅读进度上报相关的延迟与节流定时器。 */
function clearProgressTimers(): void {
  if (initialProgressTimer !== null) {
    window.clearTimeout(initialProgressTimer)
    initialProgressTimer = null
  }
  if (scrollProgressTimer !== null) {
    window.clearTimeout(scrollProgressTimer)
    scrollProgressTimer = null
  }
}

/** 重置当前文章的阅读进度跟踪上下文。 */
function resetProgressTracking(): void {
  clearProgressTimers()
  trackedDocId = null
  maxReportedPercent = -1
  lastReportedHeadingId = ''
}

/**
 * 计算当前页面垂直滚动对应的阅读完成百分比（0~100）。
 *
 * @returns 四舍五入并限制在 0~100 范围内的阅读百分比
 */
function computeScrollProgress(): number {
  const docEl = document.documentElement
  const scrollable = docEl.scrollHeight - window.innerHeight
  if (scrollable <= 24) {
    return 100
  }
  const ratio = window.scrollY / scrollable
  return Math.max(0, Math.min(100, Math.round(ratio * 100)))
}

/**
 * 安全解码路由 hash 片段为标题元素 ID，防止畸形编码抛出异常。
 *
 * @param hash 原始路由 hash 字符串
 * @returns 解码并去除首尾空白后的标题 ID
 */
function safeDecodeHash(hash: string): string {
  const raw = hash.startsWith('#') ? hash.slice(1) : hash
  if (!raw) return ''
  try {
    return decodeURIComponent(raw).trim()
  } catch {
    return raw.trim()
  }
}

/**
 * 若当前路由携带 hash 锚点且尚未定位过，则平滑滚动至对应正文标题。
 *
 * @returns 异步定位完成后的 Promise
 */
async function scrollToRouteHashIfNeeded(): Promise<void> {
  const doc = note.value
  if (!doc || isEditing.value) return
  const hashId = safeDecodeHash(route.hash)
  if (!hashId) return
  const hashKey = `${doc.id}#${hashId}`
  if (lastScrolledHashKey === hashKey) return

  await nextTick()
  const target = document.getElementById(hashId)
  if (!target) return

  lastScrolledHashKey = hashKey
  activeHeadingId.value = hashId
  target.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

/**
 * 向后端静默上报当前登录用户的阅读进度百分比与最近停留标题 ID。
 *
 * @param docId 目标文档 ID
 * @param percent 当前计算出的阅读百分比
 * @param headingId 当前视口激活的标题锚点 ID
 * @param force 是否忽略增量阈值强制上报
 * @returns 异步上报完成后的 Promise
 */
async function sendReadProgress(
  docId: string,
  percent: number,
  headingId: string,
  force = false,
): Promise<void> {
  if (!authStore.isAuthenticated || isEditing.value || note.value?.id !== docId) return

  const clampedPercent = Math.max(0, Math.min(100, Math.round(percent)))
  const cleanHeading = headingId.trim()
  const nextPercent = Math.max(clampedPercent, maxReportedPercent >= 0 ? maxReportedPercent : 0)
  const percentIncreased =
    maxReportedPercent < 0 ||
    clampedPercent >= maxReportedPercent + 5 ||
    (clampedPercent === 100 && maxReportedPercent < 100)
  const headingChanged = Boolean(cleanHeading) && cleanHeading !== lastReportedHeadingId

  if (!force && !percentIncreased && !headingChanged) return

  maxReportedPercent = Math.max(maxReportedPercent, nextPercent)
  if (cleanHeading) {
    lastReportedHeadingId = cleanHeading
  }

  try {
    await upsertReadProgress(docId, {
      progressPercent: nextPercent,
      ...(cleanHeading ? { lastHeadingId: cleanHeading } : {}),
    })
  } catch {
    // 静默忽略阅读进度上报异常，绝不打断阅读体验
  }
}

/**
 * 在打开文章后延迟发起首次阅读进度上报，避免快速划过造成无效写入。
 *
 * @param docId 目标文档 ID
 */
function scheduleInitialProgressReport(docId: string): void {
  clearProgressTimers()
  if (!authStore.isAuthenticated || isEditing.value) return

  trackedDocId = docId
  maxReportedPercent = -1
  lastReportedHeadingId = ''

  initialProgressTimer = window.setTimeout(() => {
    initialProgressTimer = null
    if (!authStore.isAuthenticated || isEditing.value || note.value?.id !== docId) return
    const percent = computeScrollProgress()
    void sendReadProgress(docId, percent, activeHeadingId.value, true)
  }, 800)
}

/** 调度滚动防抖后的阅读进度上报（2000ms）。 */
function scheduleScrollProgressReport(): void {
  if (!authStore.isAuthenticated || isEditing.value || !note.value) return
  const docId = note.value.id
  if (trackedDocId !== docId) return
  if (scrollProgressTimer !== null) {
    window.clearTimeout(scrollProgressTimer)
  }
  scrollProgressTimer = window.setTimeout(() => {
    scrollProgressTimer = null
    if (!authStore.isAuthenticated || isEditing.value || note.value?.id !== docId) return
    const percent = computeScrollProgress()
    void sendReadProgress(docId, percent, activeHeadingId.value, false)
  }, 2000)
}

/** 监听阅读视图页面滚动事件以触发阅读进度防抖上报。 */
function handleReaderScroll(): void {
  if (!authStore.isAuthenticated || isEditing.value || !note.value) return
  scheduleScrollProgressReport()
}

/**
 * 接收右侧大纲组件同步的当前激活标题 ID，并按需触发阅读进度更新。
 *
 * @param id 当前激活的标题锚点 ID
 */
function handleActiveHeadingChange(id: string): void {
  activeHeadingId.value = id
  if (id && trackedDocId && authStore.isAuthenticated && !isEditing.value) {
    scheduleScrollProgressReport()
  }
}

/** 根据当前文章标题与站点名称同步浏览器标签页标题。 */
function updateDocumentTitle(): void {
  const siteTitle = siteStore.site.title || '知阁'
  if (note.value?.title) {
    document.title = `${note.value.title} · ${siteTitle}`
  } else {
    document.title = `笔记 · ${siteTitle}`
  }
}

/**
 * 拉取完整左侧目录树数据并同步顶栏专题列表。
 *
 * @returns 最新目录树节点数组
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
 * 按 Slug 加载文章详情，并根据 URL 查询参数自动进入编辑态或恢复锚点与阅读进度跟踪。
 *
 * @param slug 目标文章唯一 Slug
 * @returns 异步加载完成后的 Promise
 */
async function loadNote(slug: string): Promise<void> {
  if (!slug) {
    note.value = null
    noteError.value = ''
    noteErrorStatus.value = null
    return
  }

  const seq = ++activeLoadSeq
  noteLoading.value = true
  noteError.value = ''
  noteErrorStatus.value = null

  try {
    const detail = await getNoteBySlug(slug)
    if (seq !== activeLoadSeq) return
    note.value = detail
    tocItems.value = detail.toc ?? []
    activeHeadingId.value = ''
    updateDocumentTitle()

    // 若 URL 带 ?edit=1 且已登录，自动切入原地编辑态
    if (route.query.edit === '1' && authStore.isAuthenticated) {
      resetProgressTracking()
      await enterEditMode(detail)
    } else if (route.query.edit === '1' && !authStore.isAuthenticated) {
      void router.replace({ path: route.path })
      void scrollToRouteHashIfNeeded()
    } else {
      void scrollToRouteHashIfNeeded()
      scheduleInitialProgressReport(detail.id)
    }
  } catch (error: unknown) {
    if (seq !== activeLoadSeq) return
    note.value = null
    if (error instanceof ApiError) {
      noteErrorStatus.value = error.status ?? null
      noteError.value = error.message || '笔记不存在或无权访问'
    } else {
      noteErrorStatus.value = null
      noteError.value = '加载文章失败，请稍后重试'
    }
  } finally {
    if (seq === activeLoadSeq) {
      noteLoading.value = false
    }
  }
}

/**
 * 处理 `/notes` 索引路由，自动重定向至指定专题或全站第一篇可读文档。
 *
 * @returns 异步解析与跳转完成后的 Promise
 */
async function handleIndexRoute(): Promise<void> {
  const list = await fetchTree()
  if (preferredSectionSlug.value) {
    const section = findTopSectionNode(list, preferredSectionSlug.value)
    if (section) {
      const firstInSection = findFirstDocSlug([section])
      if (firstInSection) {
        await router.replace(`/notes/${encodeURIComponent(firstInSection)}`)
        return
      }
      note.value = null
      noteError.value = ''
      isEditing.value = false
      updateDocumentTitle()
      return
    }
  }
  const firstSlug = findFirstDocSlug(list)
  if (firstSlug) {
    await router.replace(`/notes/${encodeURIComponent(firstSlug)}`)
  } else {
    note.value = null
    noteError.value = ''
    isEditing.value = false
    updateDocumentTitle()
  }
}

/**
 * 在站长模式下加载全站已有分类与标签候选列表，供编辑器元信息栏选择。
 *
 * @returns 异步加载完成后的 Promise
 */
async function loadTaxonomies(): Promise<void> {
  if (!authStore.isAuthenticated) return
  try {
    const data = await getNoteTaxonomies()
    availableCategories.value = data.categories ?? []
    availableTags.value = data.tags ?? []
  } catch {
    // 候选分类/标签加载失败不阻塞编辑，站长仍可手动输入
  }
}

/**
 * 归一化更新编辑态草稿分类字段。
 *
 * @param value 选择器返回的原始分类值
 */
function handleDraftCategoryUpdate(value: string | null): void {
  draftCategory.value = normalizeCategory(value)
}

/**
 * 归一化更新编辑态草稿标签数组，超上限时给出提示。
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
 * 聚焦当前激活模式对应的编辑器输入区域。
 *
 * @returns 异步等待挂载并完成聚焦后的 Promise
 */
async function focusActiveEditor(): Promise<void> {
  await nextTick()
  if (!isEditing.value || draftLoading.value) return
  if (editorMode.value === 'visual') {
    visualEditorRef.value?.focus()
  } else if (editorViewMode.value !== 'preview') {
    editorRef.value?.focus()
  }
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
  if (isEditing.value && !draftLoading.value) {
    await focusActiveEditor()
  }
}

/**
 * 拉取草稿详情并原地切换至编辑器视图（默认按持久化偏好打开可视化或源码模式）。
 *
 * @param targetNote 指定进入编辑态的笔记详情，默认取当前文章
 * @returns 异步进入编辑态完成后的 Promise
 */
async function enterEditMode(targetNote?: NoteDetail): Promise<void> {
  const doc = targetNote ?? note.value
  if (!doc || !authStore.isAuthenticated) return

  clearAutoSave()
  resetProgressTracking()
  draftLoading.value = true
  isEditing.value = true
  let loaded = false
  void loadTaxonomies()
  try {
    const draft = await getNoteDraft(doc.id)
    applyDraftState(draft)
    loaded = true
    if (route.query.edit !== '1') {
      void router.replace({ path: route.path, query: { ...route.query, edit: '1' } })
    }
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '无法加载草稿内容')
    isEditing.value = false
  } finally {
    draftLoading.value = false
  }
  if (loaded && isEditing.value) {
    void focusActiveEditor()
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
}

/** 对草稿变更执行 1500ms 防抖调度以触发静默自动保存。 */
function scheduleAutoSave(): void {
  if (!isEditing.value || draftLoading.value) return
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
 * 立即将当前草稿内容与元信息保存至后端，并同步刷新阅读元信息与目录树状态。
 *
 * @param silent 是否静默保存（自动保存或发布前保存时不弹成功提示）
 * @returns 保存成功或无变更时返回 true，失败返回 false
 */
async function saveDraftNow(silent = false): Promise<boolean> {
  const doc = note.value
  if (!doc || !isEditing.value) return true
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
    draftUpdatedAt.value = saved.updatedAt
    saveState.value = 'saved'

    // 同步当前阅读元信息与目录状态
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
    if (isEditing.value && !draftLoading.value) {
      scheduleAutoSave()
    }
  },
  { deep: true },
)

/**
 * 退出原地编辑态；若存在未保存修改则先自动保存，保存失败时提示用户确认。
 *
 * @returns 异步退出流程完成后的 Promise
 */
async function exitEditMode(): Promise<void> {
  if (!isEditing.value) return
  if (isDirty.value) {
    const ok = await saveDraftNow(true)
    if (!ok) {
      dialog.warning({
        title: '草稿尚未保存成功',
        content: '自动保存失败，是否放弃本次未保存修改并返回阅读？',
        positiveText: '放弃并返回',
        negativeText: '继续编辑',
        onPositiveClick: () => {
          void finalizeExitEdit()
        },
      })
      return
    }
  }
  await finalizeExitEdit()
}

/**
 * 清理编辑状态、移除 URL 中的 edit 参数并重新加载阅读态正文。
 *
 * @returns 异步切换完成后的 Promise
 */
async function finalizeExitEdit(): Promise<void> {
  clearAutoSave()
  isEditing.value = false
  const nextQuery = { ...route.query }
  delete nextQuery.edit
  await router.replace({ path: route.path, query: nextQuery })
  if (currentSlug.value) {
    await loadNote(currentSlug.value)
  }
}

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
 * 确认发布当前草稿为新版本快照，发布前确保最新修改已落库并刷新树与文章详情。
 *
 * @returns 异步发布完成后的 Promise
 */
async function handleConfirmPublish(): Promise<void> {
  const doc = note.value
  if (!doc || publishing.value) return

  publishing.value = true
  try {
    // 发布前确保最新草稿已落库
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
    publishModalOpen.value = false
    toastSuccess(`已发布版本 v${result.versionNo}`)

    // 刷新文章、目录树与分类/标签候选
    await Promise.all([
      fetchTree(),
      loadNote(result.slug || currentSlug.value),
      loadTaxonomies(),
    ])
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '发布失败，请稍后重试')
  } finally {
    publishing.value = false
  }
}

/**
 * 处理历史版本回滚至草稿后的回调，同步编辑器状态与目录树。
 *
 * @param restoredDraft 回滚后后端返回的最新草稿对象
 */
function handleVersionRestored(restoredDraft: NoteDraft): void {
  applyDraftState(restoredDraft)
  void fetchTree()
  if (note.value && !isEditing.value) {
    void loadNote(currentSlug.value)
  }
}

/**
 * 在分栏对照模式下将编辑器顶部行号同步给右侧实时预览面板滚动定位。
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
 * 处理左侧目录树文档节点点击并导航至对应阅读页。
 *
 * @param node 被点击的目录节点
 * @returns 路由导航完成后的 Promise
 */
async function handleSelectNode(node: NoteTreeNode): Promise<void> {
  if (node.nodeType !== 'DOC' || !node.slug) return
  if (node.slug === currentSlug.value && !route.query.edit) return
  await router.push(`/notes/${encodeURIComponent(node.slug)}`)
}

/**
 * 处理目录树顶层专题切换事件，跳转到该专题首篇文档或空专题占位视图。
 *
 * @param section 被选中的一级专题
 * @returns 路由导航完成后的 Promise
 */
async function handleSelectSection(section: TopSectionItem): Promise<void> {
  if (section.firstDocSlug) {
    if (section.firstDocSlug === currentSlug.value && !route.query.edit) return
    await router.push(`/notes/${encodeURIComponent(section.firstDocSlug)}`)
    return
  }
  await router.push({ path: '/notes', query: { section: section.slug } })
}

/**
 * 将当前激活的一级专题 ID 同步至站点 Store，供顶栏导航高亮。
 *
 * @param sectionId 当前激活的专题 ID，无则为 null
 */
function handleActiveSectionChange(sectionId: string | null): void {
  siteStore.setActiveSectionId(sectionId)
}

/**
 * 在拖拽重排完成后更新本地目录树与顶栏专题缓存。
 *
 * @param nextNodes 后端返回的最新完整目录树
 */
function handleTreeUpdated(nextNodes: NoteTreeNode[]): void {
  treeNodes.value = nextNodes
  siteStore.setTopSectionsFromTree(nextNodes)
}

/**
 * 在目录树新建或导入文档节点成功后刷新树并进入新文档编辑态。
 *
 * @param created 新建成功的目录节点
 * @returns 异步刷新与跳转完成后的 Promise
 */
async function handleNodeCreated(created: NoteTreeNode): Promise<void> {
  await fetchTree()
  if (created.nodeType === 'DOC' && created.slug) {
    await router.push({
      path: `/notes/${encodeURIComponent(created.slug)}`,
      query: { edit: '1', _r: String(Date.now()) },
    })
  }
}

/**
 * 在目录树修改节点属性后刷新目录树，若影响当前文章则同步更新阅读/编辑态元数据与路由 Slug。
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
    if (isEditing.value) {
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
      void loadTaxonomies()
    }
    if (updated.slug && updated.slug !== currentSlug.value) {
      await router.replace({
        path: `/notes/${encodeURIComponent(updated.slug)}`,
        query: route.query,
      })
    } else {
      await loadNote(currentSlug.value)
    }
  }
}

/**
 * 在目录树删除节点后刷新目录树，若当前打开的文章位于被删除子树内则跳转回索引路由。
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
    isEditing.value = false
    clearAutoSave()
    resetProgressTracking()
    note.value = null
    await router.replace('/notes')
    await handleIndexRoute()
  }
}

/**
 * 在空目录或空专题下创建第一篇公开笔记并立即进入原地编辑态。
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
      path: `/notes/${encodeURIComponent(created.slug)}`,
      query: { edit: '1', _r: String(Date.now()) },
    })
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '新建笔记失败')
  } finally {
    creatingFirst.value = false
  }
}

// ---------- 离开守卫（防止丢失未保存草稿） ----------
/**
 * 在离开当前编辑文档前弹出确认弹窗，提供先保存再离开或取消跳转的选项。
 *
 * @returns 允许继续跳转时解析为 true，否则解析为 false
 */
function confirmDiscardUnsaved(): Promise<boolean> {
  return new Promise((resolve) => {
    dialog.warning({
      title: '有未保存的草稿修改',
      content: '离开当前编辑状态将丢失尚未保存的修改，是否先自动保存后再离开？',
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
        isEditing.value = false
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
    resetProgressTracking()
    lastScrolledHashKey = ''
    isEditing.value = false
  }
  return true
})

watch(
  [() => route.params.slug, () => route.query._r, () => route.query.section],
  async ([slug], prev) => {
    const slugStr = typeof slug === 'string' ? slug : ''
    const refreshChanged = prev && route.query._r !== undefined
    if (!slugStr) {
      await handleIndexRoute()
      return
    }
    if (!treeLoadedOnce.value || refreshChanged) {
      await fetchTree()
    }
    if (route.query.edit !== '1') {
      isEditing.value = false
    }
    await loadNote(slugStr)
  },
)

watch(
  () => tocItems.value,
  () => {
    void scrollToRouteHashIfNeeded()
  },
  { flush: 'post' },
)

watch(
  () => route.hash,
  (nextHash, prevHash) => {
    if (nextHash !== prevHash) {
      lastScrolledHashKey = ''
      void scrollToRouteHashIfNeeded()
    }
  },
)

watch(
  () => authStore.isAuthenticated,
  async () => {
    await fetchTree()
    if (currentSlug.value) {
      if (!authStore.isAuthenticated) {
        isEditing.value = false
        clearAutoSave()
        resetProgressTracking()
      }
      await loadNote(currentSlug.value)
    } else {
      resetProgressTracking()
      await handleIndexRoute()
    }
  },
)

watch(
  () => siteStore.site.title,
  () => updateDocumentTitle(),
)

onMounted(async () => {
  window.addEventListener('beforeunload', handleBeforeUnload)
  window.addEventListener('scroll', handleReaderScroll, { passive: true })
  if (!currentSlug.value) {
    await handleIndexRoute()
  } else {
    await Promise.all([fetchTree(), loadNote(currentSlug.value)])
  }
})

onBeforeUnmount(() => {
  clearAutoSave()
  resetProgressTracking()
  siteStore.setActiveSectionId(null)
  window.removeEventListener('beforeunload', handleBeforeUnload)
  window.removeEventListener('scroll', handleReaderScroll)
})
</script>

<template>
  <NoteLayout
    :editing="isEditing"
    :hide-toc="isEditing || !note || displayedToc.length === 0"
    :sidebar-collapsed="sidebarCollapsed"
    @toggle-sidebar="sidebarCollapsed = !sidebarCollapsed"
  >
    <!-- 左栏：目录树 -->
    <template #sidebar>
      <NoteSidebarTree
        :nodes="treeNodes"
        :active-slug="currentSlug"
        :preferred-section-slug="preferredSectionSlug"
        :owner-mode="ownerMode"
        :loading="treeLoading"
        @select-node="handleSelectNode"
        @select-section="handleSelectSection"
        @active-section-change="handleActiveSectionChange"
        @tree-updated="handleTreeUpdated"
        @node-created="handleNodeCreated"
        @node-updated="handleNodeUpdated"
        @node-deleted="handleNodeDeleted"
        @request-refresh="fetchTree"
      />
    </template>

    <!-- 右栏：大纲 TOC -->
    <template #toc>
      <NoteToc
        :items="displayedToc"
        :container-el="activeArticleEl"
        @active-change="handleActiveHeadingChange"
      />
    </template>

    <!-- ========== 原地编辑态（可视化 / 源码双模） ========== -->
    <div v-if="isEditing && note" class="nv-editor-shell">
      <!-- 紧凑编辑工具栏 -->
      <div class="nv-editor-bar">
        <div class="flex min-w-0 flex-1 items-center gap-1.5 sm:gap-2">
          <button
            type="button"
            class="nv-bar-icon-btn hidden lg:inline-flex"
            :title="sidebarCollapsed ? '展开目录' : '收起目录'"
            @click="sidebarCollapsed = !sidebarCollapsed"
          >
            <PanelLeftOpen v-if="sidebarCollapsed" :size="15.5" />
            <PanelLeftClose v-else :size="15.5" />
          </button>

          <input
            v-model="draftTitle"
            type="text"
            class="nv-title-input"
            placeholder="输入文章标题…"
            maxlength="120"
          />

          <button
            type="button"
            class="nv-vis-btn"
            :class="draftVisibility === 'PRIVATE' ? 'is-private' : 'is-public'"
            :title="draftVisibility === 'PRIVATE' ? '当前私密，点击改为公开' : '当前公开，点击改为私密'"
            @click="toggleVisibility"
          >
            <Lock v-if="draftVisibility === 'PRIVATE'" :size="12" />
            <Globe v-else :size="12" />
            <span class="hidden sm:inline">{{ draftVisibility === 'PRIVATE' ? '私密' : '公开' }}</span>
          </button>

          <!-- 保存状态 -->
          <span class="nv-save-badge" :class="`is-${saveState}`" :title="saveErrorMsg || undefined">
            <Loader2 v-if="saveState === 'saving'" :size="11.5" class="animate-spin" />
            <Check v-else-if="saveState === 'saved' && !isDirty" :size="11.5" />
            <span class="hidden md:inline">{{ saveStatusLabel }}</span>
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
              class="nv-editor-mode-btn"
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
              class="nv-editor-mode-btn"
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
              class="nv-mode-btn"
              :class="{ 'is-active': editorViewMode === 'edit' }"
              title="纯编辑"
              @click="editorViewMode = 'edit'"
            >
              <SquarePen :size="13.5" />
            </button>
            <button
              type="button"
              class="nv-mode-btn"
              :class="{ 'is-active': editorViewMode === 'split' }"
              title="分栏对照"
              @click="editorViewMode = 'split'"
            >
              <Columns2 :size="13.5" />
            </button>
            <button
              type="button"
              class="nv-mode-btn"
              :class="{ 'is-active': editorViewMode === 'preview' }"
              title="纯预览"
              @click="editorViewMode = 'preview'"
            >
              <Eye :size="13.5" />
            </button>
          </div>

          <button
            type="button"
            class="nv-bar-icon-btn"
            title="立即保存草稿 (Ctrl+S)"
            :disabled="saveState === 'saving'"
            @click="saveDraftNow(false)"
          >
            <Save :size="14.5" />
          </button>

          <button
            type="button"
            class="nv-bar-icon-btn"
            title="发布历史版本"
            @click="historyOpen = true"
          >
            <History :size="14.5" />
          </button>

          <NButton
            size="small"
            type="primary"
            :loading="publishing"
            @click="openPublishModal"
          >
            <template #icon><Send :size="13" /></template>
            发布
          </NButton>

          <NButton size="small" secondary @click="exitEditMode">
            <span class="sm:hidden">返回</span>
            <span class="hidden sm:inline">返回阅读</span>
          </NButton>
        </div>
      </div>

      <!-- 分类与标签紧凑元信息栏 -->
      <div v-if="!draftLoading" class="nv-editor-meta-bar">
        <div class="nv-meta-field nv-meta-category">
          <span class="nv-meta-label">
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

        <div class="nv-meta-field nv-meta-tags">
          <span class="nv-meta-label">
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
        class="nv-visual-pane min-h-0 flex-1 overflow-hidden"
      >
        <VisualMarkdownEditor
          ref="visualEditorRef"
          v-model="draftContent"
          @save="saveDraftNow(false)"
        />
      </div>

      <div
        v-else
        class="nv-editor-panes"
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

    <!-- ========== 阅读态 ========== -->
    <div v-else class="nv-reader-col">
      <!-- 加载骨架 -->
      <div v-if="noteLoading && !note" class="space-y-6 py-4">
        <div class="h-4 w-40 rounded bg-muted animate-pulse" />
        <div class="h-9 w-3/4 rounded bg-muted animate-pulse" />
        <div class="h-4 w-56 rounded bg-muted animate-pulse" />
        <div class="space-y-3 pt-4">
          <div v-for="n in 8" :key="n" class="h-4 rounded bg-muted animate-pulse" :style="{ width: `${70 + ((n * 11) % 28)}%` }" />
        </div>
      </div>

      <!-- 错误或 404 态 -->
      <div
        v-else-if="noteError"
        class="flex flex-col items-center justify-center rounded-card border border-line bg-subtle/60 px-6 py-20 text-center"
      >
        <span class="inline-flex h-12 w-12 items-center justify-center rounded-card bg-muted text-ink-faint">
          <Lock v-if="noteErrorStatus === 403" :size="20" />
          <FileText v-else :size="20" />
        </span>
        <h1 class="mt-4 text-[18px] font-semibold text-ink-primary">
          {{ noteErrorStatus === 403 ? '该文章为私密内容' : '未找到该笔记' }}
        </h1>
        <p class="mt-1.5 max-w-[380px] text-[13.5px] text-ink-muted">
          {{ noteError }}
        </p>
        <div class="mt-6 flex items-center gap-3">
          <RouterLink
            to="/"
            class="inline-flex h-9 items-center gap-1.5 rounded-control border border-line bg-elevated px-4 text-[13px] font-medium text-ink-secondary hover:border-line-strong hover:text-ink-primary"
          >
            <ArrowLeft :size="14" />
            返回首页
          </RouterLink>
          <RouterLink
            v-if="!authStore.isAuthenticated"
            :to="{ path: '/login', query: { redirect: route.fullPath } }"
            class="inline-flex h-9 items-center rounded-control bg-accent px-4 text-[13px] font-medium text-[var(--zg-text-on-accent)] hover:bg-accent-hover"
          >
            站长登录
          </RouterLink>
        </div>
      </div>

      <!-- 尚无任何笔记的空状态（或选中了空专题） -->
      <div
        v-else-if="!currentSlug && !noteLoading"
        class="flex flex-col items-center justify-center rounded-card border border-dashed border-line-strong bg-subtle/50 px-6 py-24 text-center"
      >
        <span class="inline-flex h-12 w-12 items-center justify-center rounded-card bg-muted text-ink-faint">
          <Folder v-if="activeEmptySection" :size="22" />
          <FileText v-else :size="22" />
        </span>
        <h1 class="mt-4 text-[18px] font-semibold text-ink-primary">
          {{ activeEmptySection ? `「${activeEmptySection.title}」暂无文档` : '暂无可阅读的笔记' }}
        </h1>
        <p class="mt-1.5 max-w-[380px] text-[13.5px] text-ink-muted">
          {{
            activeEmptySection
              ? ownerMode
                ? '可以在左侧目录栏添加文档/子分组/导入 .md，或直接在该专题下新建第一篇笔记。'
                : '该专题内容正在准备中，请稍后再来访问。'
              : ownerMode
                ? '你可以在左侧目录栏新建文档或导入 .md 文件，也可以直接点击下方开始写作。'
                : '站长正在准备内容，请稍后再来访问。'
          }}
        </p>
        <button
          v-if="ownerMode"
          type="button"
          :disabled="creatingFirst"
          class="mt-6 inline-flex h-9 items-center gap-1.5 rounded-control bg-accent px-4 text-[13.5px] font-medium text-[var(--zg-text-on-accent)] cursor-pointer transition-colors hover:bg-accent-hover disabled:opacity-50"
          @click="handleCreateFirstNote(activeEmptySection ? activeEmptySection.id : ROOT_PARENT_ID)"
        >
          <FilePlus2 :size="15" />
          {{ activeEmptySection ? '在该专题新建文档' : '新建第一篇笔记' }}
        </button>
      </div>

      <!-- 正文阅读视图 -->
      <article v-else-if="note" class="nv-article">
        <!-- 顶部：面包屑 + 站长原地操作按钮 -->
        <div class="mb-5 flex flex-wrap items-start justify-between gap-3">
          <nav
            v-if="note.breadcrumbs.length > 0"
            class="flex flex-wrap items-center gap-1 text-[12.5px] text-ink-muted"
            aria-label="面包屑"
          >
            <RouterLink to="/notes" class="transition-colors hover:text-ink-primary">笔记</RouterLink>
            <template v-for="(crumb, idx) in note.breadcrumbs" :key="`${crumb.slug}-${idx}`">
              <ChevronRight :size="12.5" class="text-ink-faint" />
              <RouterLink
                v-if="crumb.readable && crumb.slug && crumb.slug !== note.slug"
                :to="`/notes/${encodeURIComponent(crumb.slug)}`"
                class="transition-colors hover:text-ink-primary"
              >
                {{ crumb.title }}
              </RouterLink>
              <span
                v-else
                :class="crumb.slug === note.slug ? 'text-ink-primary font-medium' : 'text-ink-muted'"
              >
                {{ crumb.title }}
              </span>
            </template>
          </nav>
          <div v-else />

          <!-- 站长专属右上角原地操作区 -->
          <div v-if="canEditCurrent" class="flex shrink-0 items-center gap-1.5">
            <button
              type="button"
              class="nv-header-icon-btn"
              title="历史版本"
              aria-label="历史版本"
              @click="historyOpen = true"
            >
              <History :size="14.5" />
            </button>
            <button
              type="button"
              class="nv-edit-btn"
              @click="enterEditMode()"
            >
              <Pencil :size="13.5" />
              编辑
            </button>
          </div>
        </div>

        <!-- 标题与状态标签 -->
        <header class="mb-8 border-b border-line-subtle pb-6">
          <h1 class="text-[clamp(1.65rem,2.8vw,2.15rem)] font-bold leading-[1.22] tracking-[-0.03em] text-ink-primary [text-wrap:balance]">
            {{ note.title }}
          </h1>

          <div class="zg-tabular mt-4 flex flex-wrap items-center gap-x-4 gap-y-2 text-[12.5px] text-ink-muted">
            <span class="inline-flex items-center gap-1.5">
              <Calendar :size="13" class="text-ink-faint" />
              {{ formatDate(note.lastPublishedAt || note.updatedAt) }}
            </span>
            <span class="inline-flex items-center gap-1.5">
              <Clock :size="13" class="text-ink-faint" />
              约 {{ estimateReadMinutes(note.wordCount) }} 分钟 · {{ formatWordCount(note.wordCount) }}
            </span>
            <span v-if="note.currentVersionNo > 0" class="font-mono text-[11.5px] text-ink-faint">
              v{{ note.currentVersionNo }}
            </span>

            <span
              v-if="ownerMode && note.visibility === 'PRIVATE'"
              class="inline-flex items-center gap-1 rounded-full border border-[var(--zg-callout-warning-border)] bg-[var(--zg-callout-warning-bg)] px-2 py-0.5 text-[11px] font-medium text-[var(--zg-callout-warning-title)]"
            >
              <Lock :size="10.5" />
              私密
            </span>

            <span
              v-if="ownerMode && !note.isPublished"
              class="inline-flex items-center rounded-full bg-muted px-2 py-0.5 text-[11px] font-medium text-ink-muted"
            >
              草稿 · 未发布
            </span>
            <span
              v-else-if="ownerMode && note.hasUnpublishedChanges"
              class="inline-flex items-center gap-1 rounded-full border border-[var(--zg-callout-warning-border)] bg-[var(--zg-callout-warning-bg)] px-2 py-0.5 text-[11px] font-medium text-[var(--zg-callout-warning-title)]"
            >
              有未发布的草稿
            </span>
          </div>

          <!-- 分类与标签 -->
          <div
            v-if="note.category || (note.tags && note.tags.length > 0)"
            class="mt-3.5 flex flex-wrap items-center gap-2"
          >
            <RouterLink
              v-if="note.category"
              :to="{ path: '/', query: { category: note.category } }"
              class="nv-cat-pill"
              :style="getHueStyle(note.category)"
            >
              <Layers :size="11.5" />
              <span>{{ note.category }}</span>
            </RouterLink>

            <RouterLink
              v-for="tag in note.tags"
              :key="`note-tag-${tag}`"
              :to="{ path: '/', query: { tag } }"
              class="nv-tag-pill"
              :style="getHueStyle(tag)"
            >
              <span class="nv-tag-hash">#</span>{{ tag }}
            </RouterLink>
          </div>
        </header>

        <!-- 单渲染管线正文 -->
        <div ref="articleContainerRef">
          <MarkdownPreview
            :markdown="note.content"
            embedded
            empty-hint="这篇笔记还是空的，点击右上角「编辑」即可开始写作。"
            @toc-change="tocItems = $event"
          />
        </div>

        <!-- 底部上下篇导航 -->
        <div class="mt-14">
          <NotePrevNext
            :prev-doc="note.prevDoc"
            :next-doc="note.nextDoc"
            :accent-key="note.category || note.title"
          />
        </div>
      </article>
    </div>

    <!-- 历史版本 Diff 与回滚抽屉 -->
    <VersionHistoryDrawer
      v-if="note"
      v-model:show="historyOpen"
      :doc-id="note.id"
      :current-draft-content="isEditing ? draftContent : note.content"
      :current-draft-title="isEditing ? draftTitle : note.title"
      :current-version-no="note.currentVersionNo"
      @restored="handleVersionRestored"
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
          <strong class="text-ink-primary">{{ draftVisibility === 'PRIVATE' ? '私密（仅站长）' : '公开' }}</strong>。
        </p>

        <div
          v-if="draftCategory || draftTags.length > 0"
          class="flex flex-wrap items-center gap-1.5 rounded-control border border-line-subtle bg-subtle px-3 py-2 text-[12px]"
        >
          <span
            v-if="draftCategory"
            class="nv-cat-pill is-static"
            :style="getHueStyle(draftCategory)"
          >
            <Layers :size="11" />
            {{ draftCategory }}
          </span>
          <span
            v-for="tag in draftTags"
            :key="`pub-tag-${tag}`"
            class="nv-tag-pill is-static"
            :style="getHueStyle(tag)"
          >
            <span class="nv-tag-hash">#</span>{{ tag }}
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
  </NoteLayout>
</template>

<style scoped>
.nv-reader-col {
  width: 100%;
  max-width: var(--zg-prose-max-width);
  margin: 0 auto;
}

.nv-header-icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 31px;
  height: 31px;
  border-radius: 8px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-secondary);
  cursor: pointer;
  box-shadow: var(--zg-shadow-soft), var(--zg-specular-top);
  transition:
    border-color 140ms var(--zg-ease),
    color 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease),
    box-shadow 140ms var(--zg-ease);
}

.nv-header-icon-btn:hover {
  border-color: var(--zg-border-strong);
  background-color: var(--zg-bg-subtle);
  color: var(--zg-text-primary);
}

.nv-edit-btn {
  display: inline-flex;
  align-items: center;
  gap: 5.5px;
  height: 31px;
  padding: 0 12.5px;
  border-radius: 8px;
  border: 1px solid var(--zg-accent-border);
  background-color: var(--zg-bg-elevated);
  color: var(--zg-accent-text);
  font-size: 12.5px;
  font-weight: 600;
  cursor: pointer;
  box-shadow: var(--zg-shadow-soft), var(--zg-specular-top);
  transition:
    background-color 140ms var(--zg-ease),
    border-color 140ms var(--zg-ease),
    box-shadow 140ms var(--zg-ease),
    transform 140ms var(--zg-ease);
}

.nv-edit-btn:hover {
  background-color: var(--zg-accent-soft);
  border-color: var(--zg-accent);
  transform: translateY(-0.5px);
}

/* 原地编辑器外壳 */
.nv-editor-shell {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
  background-color: var(--zg-bg-canvas);
}

.nv-editor-bar {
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
  .nv-editor-bar {
    gap: 10px;
    padding: 0 14px;
  }
}

.nv-bar-icon-btn {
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

.nv-bar-icon-btn:hover:not(:disabled) {
  background-color: var(--zg-bg-hover);
  border-color: var(--zg-border-default);
  color: var(--zg-text-primary);
}

.nv-bar-icon-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.nv-title-input {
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

@media (min-width: 640px) {
  .nv-title-input {
    min-width: 100px;
  }
}

.nv-title-input:hover {
  background-color: var(--zg-bg-subtle);
}

.nv-title-input:focus {
  background-color: var(--zg-bg-elevated);
  border-color: var(--zg-accent-border);
}

.nv-vis-btn {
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

.nv-vis-btn.is-private {
  border-color: var(--zg-callout-warning-border);
  background-color: var(--zg-callout-warning-bg);
  color: var(--zg-callout-warning-title);
}

.nv-vis-btn.is-public:hover {
  border-color: var(--zg-border-strong);
  color: var(--zg-text-primary);
}

.nv-save-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 11.5px;
  color: var(--zg-text-faint);
  flex-shrink: 0;
}

.nv-save-badge.is-saved {
  color: var(--zg-status-ok);
}

.nv-save-badge.is-dirty {
  color: var(--zg-status-warn);
}

.nv-save-badge.is-error {
  color: var(--zg-status-err);
}

.nv-editor-mode-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  height: 24px;
  padding: 0 6px;
  border: 0;
  border-radius: 5px;
  background: transparent;
  color: var(--zg-text-muted);
  font-size: 12px;
  font-weight: 550;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 120ms var(--zg-ease), color 120ms var(--zg-ease);
}

@media (min-width: 640px) {
  .nv-editor-mode-btn {
    padding: 0 8px;
  }
}

.nv-editor-mode-btn:hover {
  color: var(--zg-text-primary);
}

.nv-editor-mode-btn.is-active {
  background-color: var(--zg-bg-elevated);
  color: var(--zg-accent-text);
  box-shadow: var(--zg-shadow-soft);
}

.nv-mode-btn {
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

.nv-mode-btn:hover {
  color: var(--zg-text-primary);
}

.nv-mode-btn.is-active {
  background-color: var(--zg-bg-elevated);
  color: var(--zg-accent-text);
  box-shadow: var(--zg-shadow-soft);
}

.nv-editor-meta-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 16px;
  padding: 7px 14px;
  border-bottom: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-subtle);
  flex-shrink: 0;
}

.nv-meta-field {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.nv-meta-category {
  width: 100%;
  max-width: 240px;
}

.nv-meta-tags {
  flex: 1;
  min-width: 220px;
}

.nv-meta-label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  font-weight: 550;
  color: var(--zg-text-muted);
  white-space: nowrap;
  flex-shrink: 0;
}

.nv-cat-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 23px;
  padding: 0 9px;
  border-radius: 6px;
  border: 1px solid var(--zg-item-border, var(--zg-accent-border));
  background-color: var(--zg-item-bg, var(--zg-accent-soft));
  color: var(--zg-item-text, var(--zg-accent-text));
  font-size: 11.5px;
  font-weight: 560;
  transition: background-color 130ms var(--zg-ease), border-color 130ms var(--zg-ease);
}

.nv-cat-pill:not(.is-static):hover {
  background-color: var(--zg-item-bg-hover, var(--zg-accent-soft-hover));
  border-color: var(--zg-item-solid, var(--zg-accent));
}

.nv-tag-pill {
  display: inline-flex;
  align-items: center;
  gap: 1.5px;
  height: 23px;
  padding: 0 8.5px;
  border-radius: 999px;
  border: 1px solid transparent;
  background-color: var(--zg-item-bg, var(--zg-bg-subtle));
  color: var(--zg-text-secondary);
  font-size: 11.5px;
  transition:
    border-color 130ms var(--zg-ease),
    background-color 130ms var(--zg-ease),
    color 130ms var(--zg-ease);
}

.nv-tag-hash {
  color: var(--zg-item-solid, var(--zg-text-faint));
  font-weight: 600;
  transition: color 130ms var(--zg-ease);
}

.nv-tag-pill:not(.is-static):hover {
  border-color: var(--zg-item-border, var(--zg-accent-border));
  background-color: var(--zg-item-bg-hover, var(--zg-accent-soft));
  color: var(--zg-item-text, var(--zg-accent-text));
}

.nv-tag-pill:not(.is-static):hover .nv-tag-hash {
  color: var(--zg-item-text, var(--zg-accent-text));
}

.nv-visual-pane {
  display: flex;
  flex-direction: column;
  width: 100%;
  background-color: var(--zg-bg-canvas);
}

.nv-visual-pane :deep(.zg-ve-shell) {
  height: 100%;
  min-height: 0;
  border: 0;
  border-radius: 0;
}

.nv-editor-panes {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr);
}

@media (min-width: 768px) {
  .nv-editor-panes.is-split {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
