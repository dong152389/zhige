<script setup lang="ts">
/**
 * 左侧笔记目录树容器组件。
 * 支持专题切换、手风琴展开、站长原地新建/重命名/编辑属性/移入回收站、单篇 Markdown 导入以及带防环路与 4 级深度校验的拖拽重排。
 */
import { computed, onBeforeUnmount, onMounted, provide, reactive, ref, watch } from 'vue'
import {
  NButton,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NRadioButton,
  NRadioGroup,
  NSelect,
  useDialog,
  type FormInst,
  type FormRules,
  type SelectOption,
} from 'naive-ui'
import {
  Check,
  ChevronsUpDown,
  FilePlus2,
  FileText,
  Folder,
  FolderPlus,
  FolderTree,
  Link2,
  Upload,
} from 'lucide-vue-next'
import { ApiError } from '@/api/http'
import {
  createNoteNode,
  deleteNoteNode,
  discardNoteDraft,
  getNoteTaxonomies,
  importMarkdownNote,
  moveNoteNode,
  updateNoteNode,
} from '@/api/notes'
import type {
  DropPosition,
  NoteDraft,
  NoteNodeType,
  NoteTreeNode,
  NoteVisibility,
} from '@/types/note'
import {
  ROOT_PARENT_ID,
  collectAncestorIds,
  extractTopSections,
  findNodeById,
  findNodeBySlug,
  resolveSidebarScope,
  validateDropToParentEnd,
  validateTreeDrop,
  type TopSectionItem,
} from '@/utils/docTree'
import { toastError, toastSuccess, toastWarning } from '@/utils/feedback'
import {
  MAX_NOTE_TAGS,
  buildTaxonomyOptions,
  normalizeCategory,
  normalizeTags,
} from '@/utils/taxonomy'
import { NOTE_TREE_CTX_KEY, type DropIndicatorState } from './noteTreeContext'
import NoteSidebarNode from './NoteSidebarNode.vue'

const props = withDefaults(
  defineProps<{
    nodes: NoteTreeNode[]
    activeSlug?: string
    preferredSectionSlug?: string
    ownerMode?: boolean
    loading?: boolean
  }>(),
  {
    activeSlug: '',
    preferredSectionSlug: '',
    ownerMode: false,
    loading: false,
  },
)

const emit = defineEmits<{
  (e: 'select-node', node: NoteTreeNode): void
  (e: 'select-section', section: TopSectionItem): void
  (e: 'active-section-change', sectionId: string | null): void
  (e: 'tree-updated', nodes: NoteTreeNode[]): void
  (e: 'node-created', node: NoteTreeNode): void
  (e: 'node-updated', node: NoteTreeNode): void
  (e: 'node-deleted', node: NoteTreeNode): void
  (e: 'draft-discarded', payload: { node: NoteTreeNode; draft: NoteDraft }): void
  (e: 'request-refresh'): void
}>()

const dialog = useDialog()
const importInputRef = ref<HTMLInputElement | null>(null)
const importing = ref(false)

const scopeMode = ref<'section' | 'all'>('section')
const switcherOpen = ref(false)
const switcherRef = ref<HTMLElement | null>(null)

const expandedIds = ref<Set<string>>(new Set())
const lastExpandedSlug = ref<string | null>(null)
const lastExpandedSectionId = ref<string | null>(null)
const draggedId = ref<string | null>(null)
const dropIndicator = ref<DropIndicatorState | null>(null)
const rootEndHover = ref(false)
const rootEndAllowed = ref(true)
const rootEndReason = ref('')
const busyMove = ref(false)

const topSections = computed(() => extractTopSections(props.nodes))
const selectableSections = computed(() =>
  props.ownerMode
    ? topSections.value
    : topSections.value.filter((section) => Boolean(section.firstDocSlug)),
)
const resolvedScope = computed(() =>
  resolveSidebarScope(props.nodes, props.activeSlug, props.preferredSectionSlug),
)
const activeSection = computed(() => resolvedScope.value.activeSection)
const effectiveScopeMode = computed<'section' | 'all'>(() =>
  props.ownerMode ? scopeMode.value : 'section',
)
const displayNodes = computed(() =>
  effectiveScopeMode.value === 'all' ? props.nodes : resolvedScope.value.scopedNodes,
)
const effectiveDepthOffset = computed(() =>
  effectiveScopeMode.value === 'all' ? 0 : resolvedScope.value.depthOffset,
)
const defaultCreateParentId = computed(() =>
  effectiveScopeMode.value === 'all'
    ? ROOT_PARENT_ID
    : resolvedScope.value.defaultCreateParentId,
)
const showScopeToggle = computed(
  () => props.ownerMode && (activeSection.value !== null || topSections.value.length > 0),
)
const switcherTitle = computed(() => {
  if (effectiveScopeMode.value === 'all') return '全部目录'
  return activeSection.value?.title ?? '全部目录'
})
const hasSwitcherMenu = computed(() => selectableSections.value.length > 0)
const createContextLabel = computed(() => {
  if (effectiveScopeMode.value === 'all' || !activeSection.value) {
    return '根目录'
  }
  return '本专题'
})
const dropTargetParentId = computed(() =>
  effectiveScopeMode.value === 'section' && activeSection.value
    ? activeSection.value.id
    : ROOT_PARENT_ID,
)
const canDropToEnd = computed(() =>
  Boolean(draggedId.value && draggedId.value !== dropTargetParentId.value),
)
const dropEndLabel = computed(() => {
  if (dropTargetParentId.value !== ROOT_PARENT_ID && activeSection.value) {
    return `移至「${activeSection.value.title}」末尾`
  }
  return '移至根目录末尾'
})
const emptyHintText = computed(() => {
  if (effectiveScopeMode.value === 'section' && activeSection.value) {
    return `「${activeSection.value.title}」暂无文档`
  }
  return '暂无目录内容'
})

watch(
  () => activeSection.value?.id ?? null,
  (sectionId) => {
    emit('active-section-change', sectionId)
  },
  { immediate: true },
)

watch(
  () => props.ownerMode,
  (isOwner) => {
    if (!isOwner) {
      scopeMode.value = 'section'
    }
  },
)

/** 手风琴自动展开：切换文档时仅展开当前文档的祖先路径（及自身若有子项）。 */
function syncAccordionExpansion(): void {
  if (props.nodes.length === 0) return

  if (props.activeSlug) {
    const current = findNodeBySlug(props.nodes, props.activeSlug)
    if (!current) return
    if (lastExpandedSlug.value === props.activeSlug) return
    const ancestors = collectAncestorIds(props.nodes, current.id) ?? []
    const next = new Set<string>(ancestors)
    if ((current.children?.length ?? 0) > 0) {
      next.add(current.id)
    }
    expandedIds.value = next
    lastExpandedSlug.value = props.activeSlug
    lastExpandedSectionId.value = activeSection.value?.id ?? null
    return
  }

  const sectionId = activeSection.value?.id ?? null
  if (lastExpandedSlug.value !== '' || lastExpandedSectionId.value !== sectionId) {
    expandedIds.value = sectionId ? new Set([sectionId]) : new Set()
    lastExpandedSlug.value = ''
    lastExpandedSectionId.value = sectionId
  }
}

watch(
  [() => props.nodes, () => props.activeSlug, () => activeSection.value?.id],
  () => {
    syncAccordionExpansion()
  },
  { immediate: true },
)

/** 切换左上角专题下拉选择器面板的展开状态。 */
function toggleSwitcher(): void {
  if (!hasSwitcherMenu.value) return
  switcherOpen.value = !switcherOpen.value
}

/** 关闭专题下拉选择器面板。 */
function closeSwitcher(): void {
  switcherOpen.value = false
}

/**
 * 选中专题下拉列表中的目标一级专题并切回「本专题」视图。
 *
 * @param section 被选中的一级专题对象
 */
function handlePickSection(section: TopSectionItem): void {
  closeSwitcher()
  scopeMode.value = 'section'
  emit('select-section', section)
}

/**
 * 监听文档点击事件，点击专题切换器外部时关闭菜单。
 *
 * @param event 原生鼠标点击事件
 */
function handleSwitcherOutsideClick(event: MouseEvent): void {
  if (!switcherOpen.value) return
  const target = event.target as Node | null
  if (target && switcherRef.value && !switcherRef.value.contains(target)) {
    closeSwitcher()
  }
}

/**
 * 监听键盘事件，按下 Escape 时关闭专题切换器菜单。
 *
 * @param event 原生键盘事件
 */
function handleSwitcherKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape' && switcherOpen.value) {
    closeSwitcher()
  }
}

onMounted(() => {
  document.addEventListener('click', handleSwitcherOutsideClick)
  document.addEventListener('keydown', handleSwitcherKeydown)
})

onBeforeUnmount(() => {
  document.removeEventListener('click', handleSwitcherOutsideClick)
  document.removeEventListener('keydown', handleSwitcherKeydown)
})

/**
 * 切换指定目录节点的展开与收起状态。
 *
 * @param nodeId 目标节点主键 ID
 */
function toggleExpand(nodeId: string): void {
  const next = new Set(expandedIds.value)
  if (next.has(nodeId)) {
    next.delete(nodeId)
  } else {
    next.add(nodeId)
  }
  expandedIds.value = next
}

// ---------- 新建 / 编辑节点弹窗 ----------
const modalOpen = ref(false)
const modalMode = ref<'create' | 'edit'>('create')
const modalSubmitting = ref(false)
const editingNodeId = ref<string | null>(null)
const formRef = ref<FormInst | null>(null)

const formModel = reactive<{
  parentId: string
  nodeType: NoteNodeType
  title: string
  slug: string
  externalUrl: string
  visibility: NoteVisibility
  category: string
  tags: string[]
}>({
  parentId: ROOT_PARENT_ID,
  nodeType: 'DOC',
  title: '',
  slug: '',
  externalUrl: '',
  visibility: 'PUBLIC',
  category: '',
  tags: [],
})

const availableCategories = ref<string[]>([])
const availableTags = ref<string[]>([])

const categoryOptions = computed(() =>
  buildTaxonomyOptions(
    availableCategories.value,
    formModel.category ? [formModel.category] : [],
  ),
)
const tagOptions = computed(() => buildTaxonomyOptions(availableTags.value, formModel.tags))
const selectedCategory = computed<string | null>(() => formModel.category || null)

/**
 * 在站长模式下加载已有分类与标签候选列表，供节点属性弹窗自动补全。
 *
 * @returns 异步请求完成后的 Promise
 */
async function loadTaxonomies(): Promise<void> {
  if (!props.ownerMode) return
  try {
    const data = await getNoteTaxonomies()
    availableCategories.value = data.categories ?? []
    availableTags.value = data.tags ?? []
  } catch {
    // 候选列表加载失败不影响手动输入分类与标签
  }
}

/**
 * 归一化更新弹窗表单中的分类字段。
 *
 * @param value 选择器返回的原始分类值
 */
function handleCategoryUpdate(value: string | null): void {
  formModel.category = normalizeCategory(value)
}

/**
 * 归一化更新弹窗表单中的标签数组，并在超过上限时给出提示。
 *
 * @param raw 选择器返回的原始标签列表
 */
function handleTagsUpdate(raw: string[] | null): void {
  const list = raw ?? []
  const normalized = normalizeTags(list)
  if (list.length > MAX_NOTE_TAGS && normalized.length === MAX_NOTE_TAGS) {
    toastWarning(`每篇文章最多添加 ${MAX_NOTE_TAGS} 个标签`)
  }
  formModel.tags = normalized
}

const nodeTypeOptions: SelectOption[] = [
  { label: '文档 (DOC)', value: 'DOC' },
  { label: '分组 (GROUP)', value: 'GROUP' },
  { label: '外链 (LINK)', value: 'LINK' },
]

const modalTitle = computed(() => {
  if (modalMode.value === 'edit') {
    return '编辑目录节点'
  }
  const typeLabel =
    formModel.nodeType === 'GROUP' ? '分组' : formModel.nodeType === 'LINK' ? '外链' : '文档'
  return formModel.parentId !== ROOT_PARENT_ID ? `新建子${typeLabel}` : `新建${typeLabel}`
})

const formRules: FormRules = {
  title: [
    {
      required: true,
      message: '请输入标题',
      trigger: ['blur', 'input'],
      transform: (v: string) => v.trim(),
    },
    { max: 120, message: '标题最多 120 个字符', trigger: ['blur', 'input'] },
  ],
  externalUrl: [
    {
      validator: (_rule, value: string) => {
        if (formModel.nodeType !== 'LINK') return true
        const trimmed = value.trim()
        if (!trimmed) return new Error('请输入外链 URL')
        if (!/^https?:\/\//i.test(trimmed)) return new Error('外链必须以 http:// 或 https:// 开头')
        return true
      },
      trigger: ['blur', 'input'],
    },
  ],
}

const createParentLabel = computed(() => {
  if (formModel.parentId === ROOT_PARENT_ID) return ''
  return findNodeById(props.nodes, formModel.parentId)?.title ?? ''
})

/**
 * 打开新建节点弹窗并初始化表单默认值。
 *
 * @param type 待新建的节点类型（DOC / GROUP / LINK）
 * @param parentId 所属父节点 ID，默认使用当前作用域父级
 */
function openCreate(type: NoteNodeType, parentId = defaultCreateParentId.value): void {
  modalMode.value = 'create'
  editingNodeId.value = null
  formModel.parentId = parentId
  formModel.nodeType = type
  formModel.title = ''
  formModel.slug = ''
  formModel.externalUrl = ''
  formModel.visibility = 'PUBLIC'
  formModel.category = ''
  formModel.tags = []
  if (type === 'DOC') {
    void loadTaxonomies()
  }
  modalOpen.value = true
}

/**
 * 打开在指定节点下新建子文档的弹窗。
 *
 * @param parent 目标父级目录节点
 */
function openCreateChild(parent: NoteTreeNode): void {
  openCreate('DOC', parent.id)
}

/**
 * 打开节点属性编辑弹窗并回填现有字段值。
 *
 * @param node 待编辑的目录节点
 */
function openEditNode(node: NoteTreeNode): void {
  modalMode.value = 'edit'
  editingNodeId.value = node.id
  formModel.parentId = node.parentId
  formModel.nodeType = node.nodeType
  formModel.title = node.title
  formModel.slug = node.slug
  formModel.externalUrl = node.externalUrl ?? ''
  formModel.visibility = node.visibility
  formModel.category = normalizeCategory(node.category)
  formModel.tags = normalizeTags(node.tags)
  if (node.nodeType === 'DOC') {
    void loadTaxonomies()
  }
  modalOpen.value = true
}

watch(
  () => formModel.nodeType,
  (nextType) => {
    if (modalOpen.value && nextType === 'DOC' && availableCategories.value.length === 0 && availableTags.value.length === 0) {
      void loadTaxonomies()
    }
  },
)

/**
 * 校验并提交新建或编辑目录节点表单。
 *
 * @returns 异步提交完成后的 Promise
 */
async function submitNodeForm(): Promise<void> {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }

  modalSubmitting.value = true
  try {
    if (modalMode.value === 'create') {
      const created = await createNoteNode({
        parentId: formModel.parentId,
        nodeType: formModel.nodeType,
        title: formModel.title.trim(),
        ...(formModel.slug.trim() ? { slug: formModel.slug.trim() } : {}),
        ...(formModel.nodeType === 'LINK' ? { externalUrl: formModel.externalUrl.trim() } : {}),
        visibility: formModel.visibility,
        ...(formModel.nodeType === 'DOC'
          ? {
              category: normalizeCategory(formModel.category),
              tags: normalizeTags(formModel.tags),
            }
          : {}),
      })
      if (formModel.parentId !== ROOT_PARENT_ID) {
        const next = new Set(expandedIds.value)
        next.add(formModel.parentId)
        expandedIds.value = next
      }
      toastSuccess(`已创建「${created.title}」`)
      modalOpen.value = false
      emit('node-created', created)
    } else if (editingNodeId.value) {
      const updated = await updateNoteNode(editingNodeId.value, {
        title: formModel.title.trim(),
        ...(formModel.slug.trim() ? { slug: formModel.slug.trim() } : {}),
        ...(formModel.nodeType === 'LINK' ? { externalUrl: formModel.externalUrl.trim() } : {}),
        visibility: formModel.visibility,
        ...(formModel.nodeType === 'DOC'
          ? {
              category: normalizeCategory(formModel.category),
              tags: normalizeTags(formModel.tags),
            }
          : {}),
      })
      toastSuccess('已更新节点信息')
      modalOpen.value = false
      emit('node-updated', updated)
    }
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '操作失败，请稍后重试')
  } finally {
    modalSubmitting.value = false
  }
}

/**
 * 弹出二次确认框并放弃指定已发布文档的未发布草稿，将其还原为当前线上已发布版本。
 *
 * @param node 存在未发布草稿的文档节点
 */
function confirmDiscardDraft(node: NoteTreeNode): void {
  dialog.warning({
    title: `还原「${node.title}」的未发布草稿？`,
    content: '将丢弃该文档所有尚未发布的草稿改动，还原为当前线上已发布版本，此操作不可撤销。',
    positiveText: '确认还原',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        const draft = await discardNoteDraft(node.id)
        toastSuccess(`已将「${draft.title}」还原为已发布版本`)
        emit('draft-discarded', { node, draft })
      } catch (error: unknown) {
        toastError(error instanceof ApiError ? error.message : '还原草稿失败，请稍后重试')
      }
    },
  })
}

/**
 * 弹出二次确认框并将指定节点（含其子节点）移入回收站。
 *
 * @param node 待删除的目录节点
 */
function confirmDeleteNode(node: NoteTreeNode): void {
  const hasChildren = (node.children?.length ?? 0) > 0
  dialog.warning({
    title: `将「${node.title}」移入回收站？`,
    content: hasChildren
      ? '该节点包含子项，将连带子节点一并移入 30 天回收站，恢复时可完整还原同批次连带子项。'
      : '移入回收站后可在 30 天内随时恢复。',
    positiveText: '移入回收站',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await deleteNoteNode(node.id)
        toastSuccess(`已将「${node.title}」移入回收站`)
        emit('node-deleted', node)
      } catch (error: unknown) {
        toastError(error instanceof ApiError ? error.message : '删除失败，请稍后重试')
      }
    },
  })
}

// ---------- 导入单篇 .md ----------
/** 触发隐藏的 `.md` 单文件导入选择框。 */
function triggerImportMd(): void {
  importInputRef.value?.click()
}

/**
 * 处理单篇 Markdown 文件选择事件并调用后端导入为草稿节点。
 *
 * @param event 原生 file input change 事件
 * @returns 异步导入完成后的 Promise
 */
async function handleImportChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement | null
  const file = input?.files?.[0]
  if (!file) return
  if (input) input.value = ''

  if (!/\.(md|markdown)$/i.test(file.name)) {
    toastWarning('请选择 .md 或 .markdown 文件')
    return
  }

  importing.value = true
  const targetParentId = defaultCreateParentId.value
  try {
    const created = await importMarkdownNote(file, targetParentId, 'PUBLIC')
    if (targetParentId !== ROOT_PARENT_ID) {
      const next = new Set(expandedIds.value)
      next.add(targetParentId)
      expandedIds.value = next
    }
    toastSuccess(`已导入「${created.title}」（草稿状态）`)
    emit('node-created', created)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '导入 Markdown 失败')
  } finally {
    importing.value = false
  }
}

// ---------- 拖放重排 ----------
/**
 * 记录开始拖拽的源节点 ID 并重置落点指示状态。
 *
 * @param nodeId 被拖拽节点的 ID
 */
function startDrag(nodeId: string): void {
  draggedId.value = nodeId
  dropIndicator.value = null
  rootEndHover.value = false
}

/**
 * 根据目标节点与落点位置实时执行环路及 4 级深度校验并更新指示器。
 *
 * @param targetId 目标节点 ID
 * @param position 相对目标节点的位置（before / inside / after）
 */
function updateDragOver(targetId: string, position: DropPosition): void {
  if (!draggedId.value) return
  rootEndHover.value = false
  const result = validateTreeDrop(props.nodes, draggedId.value, targetId, position)
  dropIndicator.value = {
    targetId,
    position,
    allowed: result.allowed,
    reason: result.reason,
  }
}

/** 清理全部拖拽与落点指示状态。 */
function clearDrag(): void {
  draggedId.value = null
  dropIndicator.value = null
  rootEndHover.value = false
  rootEndAllowed.value = true
  rootEndReason.value = ''
}

/**
 * 提交节点拖放重排操作，在前端校验通过后调用后端移动接口刷新整棵树。
 *
 * @param targetId 目标节点 ID
 * @param position 相对目标节点的位置（before / inside / after）
 * @returns 异步移动完成后的 Promise
 */
async function commitDrop(targetId: string, position: DropPosition): Promise<void> {
  const sourceId = draggedId.value
  clearDrag()
  if (!sourceId || busyMove.value) return

  const check = validateTreeDrop(props.nodes, sourceId, targetId, position)
  if (!check.allowed) {
    if (!check.isNoOp && check.reason) {
      toastWarning(check.reason)
    }
    return
  }
  if (check.isNoOp || check.targetParentId === undefined || check.targetIndex === undefined) {
    return
  }

  busyMove.value = true
  try {
    const nextTree = await moveNoteNode(sourceId, {
      targetParentId: check.targetParentId,
      targetIndex: check.targetIndex,
    })
    if (check.targetParentId !== ROOT_PARENT_ID) {
      const nextExpanded = new Set(expandedIds.value)
      nextExpanded.add(check.targetParentId)
      expandedIds.value = nextExpanded
    }
    emit('tree-updated', nextTree)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '移动节点失败')
    emit('request-refresh')
  } finally {
    busyMove.value = false
  }
}

/**
 * 处理拖拽经过「移至作用域末尾」热区时的合法性校验与视觉提示。
 *
 * @param event 原生 dragover 事件
 */
function handleRootEndDragOver(event: DragEvent): void {
  if (!props.ownerMode || !draggedId.value || !canDropToEnd.value) return
  event.preventDefault()
  dropIndicator.value = null
  const check = validateDropToParentEnd(props.nodes, draggedId.value, dropTargetParentId.value)
  rootEndHover.value = true
  rootEndAllowed.value = check.allowed
  rootEndReason.value = check.reason ?? ''
  if (event.dataTransfer) {
    event.dataTransfer.dropEffect = check.allowed ? 'move' : 'none'
  }
}

/** 鼠标离开末尾拖放热区时重置热区高亮状态。 */
function handleRootEndDragLeave(): void {
  rootEndHover.value = false
  rootEndAllowed.value = true
  rootEndReason.value = ''
}

/**
 * 将被拖拽节点移动至当前作用域（专题或根目录）末尾。
 *
 * @param event 原生 drop 事件
 * @returns 异步移动完成后的 Promise
 */
async function handleRootEndDrop(event: DragEvent): Promise<void> {
  if (!props.ownerMode || !draggedId.value || !canDropToEnd.value) return
  event.preventDefault()
  const sourceId = draggedId.value
  const targetParentId = dropTargetParentId.value
  clearDrag()
  if (busyMove.value) return

  const check = validateDropToParentEnd(props.nodes, sourceId, targetParentId)
  if (!check.allowed) {
    if (!check.isNoOp && check.reason) {
      toastWarning(check.reason)
    }
    return
  }
  if (check.isNoOp || check.targetParentId === undefined || check.targetIndex === undefined) {
    return
  }

  busyMove.value = true
  try {
    const nextTree = await moveNoteNode(sourceId, {
      targetParentId: check.targetParentId,
      targetIndex: check.targetIndex,
    })
    if (check.targetParentId !== ROOT_PARENT_ID) {
      const nextExpanded = new Set(expandedIds.value)
      nextExpanded.add(check.targetParentId)
      expandedIds.value = nextExpanded
    }
    emit('tree-updated', nextTree)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '移动节点失败')
    emit('request-refresh')
  } finally {
    busyMove.value = false
  }
}

provide(NOTE_TREE_CTX_KEY, {
  ownerMode: computed(() => props.ownerMode),
  activeSlug: computed(() => props.activeSlug),
  depthOffset: effectiveDepthOffset,
  expandedIds,
  draggedId,
  dropIndicator,
  busyMove,
  toggleExpand,
  onSelectNode: (node) => emit('select-node', node),
  openCreateChild,
  openEditNode,
  confirmDiscardDraft,
  confirmDeleteNode,
  startDrag,
  updateDragOver,
  clearDrag,
  commitDrop,
})
</script>

<template>
  <nav class="nst-wrap" aria-label="目录">
    <!-- 顶部栏：专题切换下拉 + 站长「本专题 / 全站」切换 -->
    <div class="nst-header">
      <div class="nst-scope-row">
        <div ref="switcherRef" class="nst-switcher-wrap">
          <button
            v-if="hasSwitcherMenu"
            type="button"
            class="nst-switcher-btn"
            :class="{ 'is-open': switcherOpen }"
            :aria-expanded="switcherOpen"
            aria-haspopup="menu"
            :title="`当前范围：${switcherTitle}（点击切换专题）`"
            @click="toggleSwitcher"
          >
            <FolderTree
              v-if="effectiveScopeMode === 'all' || !activeSection"
              :size="13.5"
              :stroke-width="1.95"
              class="nst-switcher-icon"
            />
            <Folder
              v-else-if="activeSection.nodeType === 'GROUP'"
              :size="13.5"
              :stroke-width="1.95"
              class="nst-switcher-icon is-accent"
            />
            <FileText
              v-else
              :size="13.5"
              :stroke-width="1.95"
              class="nst-switcher-icon is-accent"
            />
            <span class="nst-switcher-label">{{ switcherTitle }}</span>
            <ChevronsUpDown :size="13" class="nst-switcher-caret" />
          </button>

          <div v-else class="nst-static-title">
            <FolderTree :size="13.5" :stroke-width="1.95" class="nst-switcher-icon" />
            <span class="nst-switcher-label">{{ switcherTitle }}</span>
          </div>

          <Transition name="nst-pop">
            <div
              v-if="switcherOpen"
              class="nst-switcher-menu"
              role="menu"
              aria-label="切换专题"
            >
              <div class="nst-menu-head">切换专题</div>
              <ul class="nst-menu-list">
                <li v-for="section in selectableSections" :key="section.id">
                  <button
                    type="button"
                    class="nst-menu-item"
                    :class="{
                      'is-active':
                        effectiveScopeMode === 'section' && activeSection?.id === section.id,
                    }"
                    role="menuitem"
                    @click="handlePickSection(section)"
                  >
                    <Folder
                      v-if="section.nodeType === 'GROUP'"
                      :size="13.5"
                      :stroke-width="1.85"
                      class="nst-menu-item-icon"
                    />
                    <FileText
                      v-else
                      :size="13.5"
                      :stroke-width="1.85"
                      class="nst-menu-item-icon"
                    />
                    <span class="min-w-0 flex-1 truncate text-left">{{ section.title }}</span>
                    <span class="nst-menu-count">{{ section.docCount }}</span>
                    <Check
                      v-if="effectiveScopeMode === 'section' && activeSection?.id === section.id"
                      :size="13"
                      :stroke-width="2.2"
                      class="shrink-0 text-accent-text"
                    />
                  </button>
                </li>
              </ul>
            </div>
          </Transition>
        </div>

        <!-- 站长视图范围切换：本专题 | 全站 -->
        <div
          v-if="showScopeToggle"
          class="nst-seg"
          role="group"
          aria-label="目录范围"
        >
          <button
            type="button"
            class="nst-seg-btn"
            :class="{ 'is-active': scopeMode === 'section' }"
            @click="scopeMode = 'section'"
          >
            本专题
          </button>
          <button
            type="button"
            class="nst-seg-btn"
            :class="{ 'is-active': scopeMode === 'all' }"
            @click="scopeMode = 'all'"
          >
            全站
          </button>
        </div>
      </div>

      <!-- 站长原地操作条 -->
      <div v-if="ownerMode" class="nst-action-row">
        <span class="nst-action-hint">新建至{{ createContextLabel }}</span>
        <div class="nst-toolbar">
          <button
            type="button"
            class="nst-tool-btn"
            :title="`新建文档（至${createContextLabel}）`"
            aria-label="新建文档"
            @click="openCreate('DOC')"
          >
            <FilePlus2 :size="14" />
          </button>
          <button
            type="button"
            class="nst-tool-btn"
            :title="`新建分组（至${createContextLabel}）`"
            aria-label="新建分组"
            @click="openCreate('GROUP')"
          >
            <FolderPlus :size="14" />
          </button>
          <button
            type="button"
            class="nst-tool-btn"
            :title="`新建外链（至${createContextLabel}）`"
            aria-label="新建外链"
            @click="openCreate('LINK')"
          >
            <Link2 :size="14" />
          </button>
          <button
            type="button"
            class="nst-tool-btn"
            :disabled="importing"
            :title="`导入 .md 文件（至${createContextLabel}）`"
            aria-label="导入 Markdown"
            @click="triggerImportMd"
          >
            <Upload :size="14" />
          </button>
        </div>
      </div>
    </div>

    <input
      ref="importInputRef"
      type="file"
      accept=".md,.markdown,text/markdown"
      class="hidden"
      @change="handleImportChange"
    />

    <!-- 加载骨架 -->
    <div v-if="loading && nodes.length === 0" class="nst-skeleton">
      <div v-for="n in 6" :key="n" class="nst-skel-row" :style="{ width: `${62 + ((n * 17) % 32)}%` }" />
    </div>

    <!-- 空目录提示 -->
    <div v-else-if="displayNodes.length === 0" class="nst-empty">
      <p>{{ emptyHintText }}</p>
      <button
        v-if="ownerMode"
        type="button"
        class="nst-empty-btn"
        @click="openCreate('DOC')"
      >
        + 新建第一篇笔记
      </button>
    </div>

    <!-- 递归树 -->
    <template v-else>
      <ul class="nst-list">
        <NoteSidebarNode
          v-for="node in displayNodes"
          :key="node.id"
          :node="node"
        />
      </ul>

      <!-- 拖拽到当前作用域末尾热区 -->
      <div
        v-if="ownerMode && canDropToEnd"
        class="nst-root-drop"
        :class="{
          'is-active': rootEndHover && rootEndAllowed,
          'is-invalid': rootEndHover && !rootEndAllowed,
        }"
        @dragover="handleRootEndDragOver"
        @dragleave="handleRootEndDragLeave"
        @drop="handleRootEndDrop"
      >
        {{ rootEndHover && !rootEndAllowed && rootEndReason ? rootEndReason : dropEndLabel }}
      </div>
    </template>

    <!-- 站长原地新建 / 编辑节点弹窗 -->
    <NModal
      v-model:show="modalOpen"
      preset="card"
      :title="modalTitle"
      style="width: 440px; max-width: 92vw"
      :mask-closable="!modalSubmitting"
      :closable="!modalSubmitting"
    >
      <p
        v-if="modalMode === 'create' && createParentLabel"
        class="nst-modal-parent-hint"
      >
        所属父级：<span>{{ createParentLabel }}</span>
      </p>
      <NForm
        ref="formRef"
        :model="formModel"
        :rules="formRules"
        label-placement="top"
        :show-require-mark="false"
        @submit.prevent="submitNodeForm"
      >
        <NFormItem v-if="modalMode === 'create'" path="nodeType" label="节点类型">
          <NSelect v-model:value="formModel.nodeType" :options="nodeTypeOptions" />
        </NFormItem>

        <NFormItem path="title" label="标题">
          <NInput
            v-model:value="formModel.title"
            placeholder="例如：Spring Boot 4 迁移笔记"
            :disabled="modalSubmitting"
            maxlength="120"
            @keydown.enter.prevent="submitNodeForm"
          />
        </NFormItem>

        <NFormItem v-if="formModel.nodeType !== 'LINK'" path="slug" label="URL Slug（可选，留空自动生成）">
          <NInput
            v-model:value="formModel.slug"
            placeholder="例如：spring-boot-4-notes"
            :disabled="modalSubmitting"
          />
        </NFormItem>

        <NFormItem v-if="formModel.nodeType === 'LINK'" path="externalUrl" label="外链地址">
          <NInput
            v-model:value="formModel.externalUrl"
            placeholder="https://example.com"
            :disabled="modalSubmitting"
          />
        </NFormItem>

        <NFormItem path="visibility" label="可见性">
          <NRadioGroup v-model:value="formModel.visibility">
            <NRadioButton value="PUBLIC">公开</NRadioButton>
            <NRadioButton value="PRIVATE">私密（仅站长）</NRadioButton>
          </NRadioGroup>
        </NFormItem>

        <template v-if="formModel.nodeType === 'DOC'">
          <NFormItem path="category" label="分类（可选）">
            <NSelect
              :value="selectedCategory"
              :options="categoryOptions"
              filterable
              tag
              clearable
              :disabled="modalSubmitting"
              placeholder="选择或输入分类"
              @update:value="handleCategoryUpdate"
            />
          </NFormItem>

          <NFormItem path="tags" :label="`标签（可选，最多 ${MAX_NOTE_TAGS} 个）`">
            <NSelect
              :value="formModel.tags"
              :options="tagOptions"
              multiple
              filterable
              tag
              :max-tag-count="6"
              :disabled="modalSubmitting"
              placeholder="输入回车添加标签（最多 10 个）"
              @update:value="handleTagsUpdate"
            />
          </NFormItem>
        </template>
      </NForm>

      <template #footer>
        <div class="flex justify-end gap-2">
          <NButton :disabled="modalSubmitting" @click="modalOpen = false">取消</NButton>
          <NButton type="primary" :loading="modalSubmitting" @click="submitNodeForm">
            {{ modalMode === 'create' ? '创建' : '保存' }}
          </NButton>
        </div>
      </template>
    </NModal>
  </nav>
</template>

<style scoped>
.nst-wrap {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-width: 0;
}

.nst-header {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 0 2px 10px;
  margin-bottom: 8px;
  border-bottom: 1px solid var(--zg-border-subtle);
}

.nst-scope-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  min-width: 0;
}

.nst-switcher-wrap {
  position: relative;
  flex: 1;
  min-width: 0;
}

.nst-switcher-btn {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  height: 30px;
  padding: 0 7px;
  border: 1px solid transparent;
  border-radius: 7px;
  background: transparent;
  color: var(--zg-text-primary);
  font-size: 13px;
  font-weight: 620;
  cursor: pointer;
  min-width: 0;
  transition: background-color 120ms var(--zg-ease), border-color 120ms var(--zg-ease);
}

.nst-switcher-btn:hover,
.nst-switcher-btn.is-open {
  background-color: var(--zg-bg-hover);
  border-color: var(--zg-border-default);
}

.nst-static-title {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 28px;
  padding: 0 6px;
  color: var(--zg-text-primary);
  font-size: 13px;
  font-weight: 620;
  min-width: 0;
}

.nst-switcher-icon {
  flex-shrink: 0;
  color: var(--zg-text-muted);
}

.nst-switcher-icon.is-accent {
  color: var(--zg-accent-text);
}

.nst-switcher-label {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  text-align: left;
  letter-spacing: -0.01em;
}

.nst-switcher-caret {
  flex-shrink: 0;
  color: var(--zg-text-faint);
}

.nst-switcher-menu {
  position: absolute;
  top: calc(100% + 8px);
  left: 0;
  right: 0;
  z-index: 30;
  min-width: 214px;
  padding: 6px;
  border-radius: 12px;
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-popover), var(--zg-specular-top);
}

.nst-menu-head {
  padding: 3px 8px 5px;
  font-size: 10.5px;
  font-weight: 600;
  letter-spacing: 0.03em;
  color: var(--zg-text-faint);
}

.nst-menu-list {
  display: flex;
  flex-direction: column;
  gap: 1.5px;
  margin: 0;
  padding: 0;
  list-style: none;
  max-height: min(52vh, 320px);
  overflow-y: auto;
}

.nst-menu-item {
  display: flex;
  align-items: center;
  gap: 7px;
  width: 100%;
  padding: 6.5px 8px;
  border: 0;
  border-radius: 7px;
  background: transparent;
  color: var(--zg-text-secondary);
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  transition: background-color 110ms var(--zg-ease), color 110ms var(--zg-ease);
}

.nst-menu-item:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.nst-menu-item.is-active {
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-weight: 580;
}

.nst-menu-item-icon {
  flex-shrink: 0;
  color: var(--zg-text-faint);
}

.nst-menu-item.is-active .nst-menu-item-icon {
  color: var(--zg-accent-text);
}

.nst-menu-count {
  flex-shrink: 0;
  padding: 0 5.5px;
  border-radius: 999px;
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-faint);
  font-family: var(--zg-font-mono);
  font-size: 10px;
  font-weight: 500;
  font-variant-numeric: tabular-nums;
  line-height: 1.55;
}

.nst-menu-item.is-active .nst-menu-count {
  background-color: var(--zg-bg-elevated);
  color: var(--zg-accent-text);
}

.nst-pop-enter-active,
.nst-pop-leave-active {
  transition: opacity 120ms var(--zg-ease), transform 120ms var(--zg-ease);
}

.nst-pop-enter-from,
.nst-pop-leave-to {
  opacity: 0;
  transform: translateY(-4px) scale(0.985);
}

.nst-seg {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
  padding: 2px;
  border-radius: 7px;
  border: 1px solid var(--zg-border-subtle);
  background-color: var(--zg-bg-muted);
}

.nst-seg-btn {
  height: 22px;
  padding: 0 7px;
  border: 0;
  border-radius: 5px;
  background: transparent;
  color: var(--zg-text-muted);
  font-size: 11px;
  font-weight: 540;
  line-height: 1;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 120ms var(--zg-ease), color 120ms var(--zg-ease),
    box-shadow 120ms var(--zg-ease);
}

.nst-seg-btn:hover:not(.is-active) {
  color: var(--zg-text-primary);
}

.nst-seg-btn.is-active {
  background-color: var(--zg-bg-elevated);
  color: var(--zg-text-primary);
  font-weight: 600;
  box-shadow: var(--zg-shadow-soft);
}

.nst-action-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 0 4px 0 6px;
}

.nst-action-hint {
  font-size: 11px;
  font-weight: 500;
  color: var(--zg-text-faint);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.nst-modal-parent-hint {
  margin: -4px 0 12px;
  padding: 6px 10px;
  border-radius: 7px;
  background-color: var(--zg-bg-subtle);
  border: 1px solid var(--zg-border-subtle);
  font-size: 12px;
  color: var(--zg-text-muted);
}

.nst-modal-parent-hint span {
  font-weight: 580;
  color: var(--zg-text-primary);
}

.nst-toolbar {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}

.nst-tool-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--zg-text-muted);
  cursor: pointer;
  padding: 0;
  transition: background-color 120ms var(--zg-ease), color 120ms var(--zg-ease);
}

.nst-tool-btn:hover:not(:disabled) {
  background-color: var(--zg-bg-hover);
  color: var(--zg-accent-text);
}

.nst-tool-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.nst-list {
  display: flex;
  flex-direction: column;
  gap: 1.5px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.nst-root-drop {
  margin-top: 10px;
  padding: 9px 10px;
  border-radius: 8px;
  border: 1.5px dashed var(--zg-border-strong);
  text-align: center;
  font-size: 11.5px;
  color: var(--zg-text-faint);
  transition: border-color 120ms var(--zg-ease), background-color 120ms var(--zg-ease),
    color 120ms var(--zg-ease);
}

.nst-root-drop.is-active {
  border-color: var(--zg-accent);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
}

.nst-root-drop.is-invalid {
  border-color: var(--zg-status-err);
  background-color: var(--zg-status-err-bg);
  color: var(--zg-status-err);
}

.nst-skeleton {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 6px;
}

.nst-skel-row {
  height: 18px;
  border-radius: 6px;
  background-color: var(--zg-bg-muted);
  animation: nst-pulse 1.5s ease-in-out infinite;
}

@keyframes nst-pulse {
  0%,
  100% {
    opacity: 0.55;
  }
  50% {
    opacity: 1;
  }
}

.nst-empty {
  padding: 28px 12px;
  text-align: center;
  font-size: 12.5px;
  color: var(--zg-text-faint);
}

.nst-empty-btn {
  margin-top: 12px;
  height: 30px;
  padding: 0 12px;
  border-radius: 7px;
  border: 1px solid var(--zg-accent-border);
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-size: 12px;
  font-weight: 560;
  cursor: pointer;
  transition: background-color 120ms var(--zg-ease);
}

.nst-empty-btn:hover {
  background-color: var(--zg-accent-soft-hover);
}
</style>
