<script setup lang="ts">
import { computed, provide, reactive, ref, watch } from 'vue'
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
  FilePlus2,
  FolderPlus,
  Link2,
  Upload,
} from 'lucide-vue-next'
import { ApiError } from '@/api/http'
import {
  createNoteNode,
  deleteNoteNode,
  getNoteTaxonomies,
  importMarkdownNote,
  moveNoteNode,
  updateNoteNode,
} from '@/api/notes'
import type {
  DropPosition,
  NoteNodeType,
  NoteTreeNode,
  NoteVisibility,
} from '@/types/note'
import {
  ROOT_PARENT_ID,
  collectAncestorIds,
  collectExpandableIds,
  findNodeBySlug,
  validateDropToRootEnd,
  validateTreeDrop,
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
    ownerMode?: boolean
    loading?: boolean
  }>(),
  {
    activeSlug: '',
    ownerMode: false,
    loading: false,
  },
)

const emit = defineEmits<{
  (e: 'select-node', node: NoteTreeNode): void
  (e: 'tree-updated', nodes: NoteTreeNode[]): void
  (e: 'node-created', node: NoteTreeNode): void
  (e: 'node-updated', node: NoteTreeNode): void
  (e: 'node-deleted', node: NoteTreeNode): void
  (e: 'request-refresh'): void
}>()

const dialog = useDialog()
const importInputRef = ref<HTMLInputElement | null>(null)
const importing = ref(false)

const expandedIds = ref<Set<string>>(new Set())
const initializedExpand = ref(false)
const draggedId = ref<string | null>(null)
const dropIndicator = ref<DropIndicatorState | null>(null)
const rootEndHover = ref(false)
const busyMove = ref(false)

function ensureAncestorsExpanded(): void {
  if (!initializedExpand.value && props.nodes.length > 0) {
    const initial = new Set<string>(collectExpandableIds(props.nodes))
    expandedIds.value = initial
    initializedExpand.value = true
  }
  if (props.activeSlug) {
    const current = findNodeBySlug(props.nodes, props.activeSlug)
    if (current) {
      const ancestors = collectAncestorIds(props.nodes, current.id)
      if (ancestors && ancestors.length > 0) {
        const next = new Set(expandedIds.value)
        for (const id of ancestors) {
          next.add(id)
        }
        expandedIds.value = next
      }
    }
  }
}

watch(
  [() => props.nodes, () => props.activeSlug],
  () => {
    ensureAncestorsExpanded()
  },
  { immediate: true },
)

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

function handleCategoryUpdate(value: string | null): void {
  formModel.category = normalizeCategory(value)
}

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

function openCreate(type: NoteNodeType, parentId = ROOT_PARENT_ID): void {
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

function openCreateChild(parent: NoteTreeNode): void {
  openCreate('DOC', parent.id)
}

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
function triggerImportMd(): void {
  importInputRef.value?.click()
}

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
  try {
    const created = await importMarkdownNote(file, ROOT_PARENT_ID, 'PUBLIC')
    toastSuccess(`已导入「${created.title}」（草稿状态）`)
    emit('node-created', created)
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '导入 Markdown 失败')
  } finally {
    importing.value = false
  }
}

// ---------- 拖放重排 ----------
function startDrag(nodeId: string): void {
  draggedId.value = nodeId
  dropIndicator.value = null
  rootEndHover.value = false
}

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

function clearDrag(): void {
  draggedId.value = null
  dropIndicator.value = null
  rootEndHover.value = false
}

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

function handleRootEndDragOver(event: DragEvent): void {
  if (!props.ownerMode || !draggedId.value) return
  event.preventDefault()
  dropIndicator.value = null
  rootEndHover.value = true
}

function handleRootEndDragLeave(): void {
  rootEndHover.value = false
}

async function handleRootEndDrop(event: DragEvent): Promise<void> {
  if (!props.ownerMode || !draggedId.value) return
  event.preventDefault()
  const sourceId = draggedId.value
  clearDrag()
  if (busyMove.value) return

  const check = validateDropToRootEnd(props.nodes, sourceId)
  if (!check.allowed || check.isNoOp || check.targetParentId === undefined || check.targetIndex === undefined) {
    return
  }

  busyMove.value = true
  try {
    const nextTree = await moveNoteNode(sourceId, {
      targetParentId: check.targetParentId,
      targetIndex: check.targetIndex,
    })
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
  expandedIds,
  draggedId,
  dropIndicator,
  busyMove,
  toggleExpand,
  onSelectNode: (node) => emit('select-node', node),
  openCreateChild,
  openEditNode,
  confirmDeleteNode,
  startDrag,
  updateDragOver,
  clearDrag,
  commitDrop,
})
</script>

<template>
  <nav class="nst-wrap" aria-label="目录">
    <!-- 顶部栏：标题 + 站长原地工具栏 -->
    <div class="nst-header">
      <span class="nst-label">目录</span>
      <div v-if="ownerMode" class="nst-toolbar">
        <button
          type="button"
          class="nst-tool-btn"
          title="新建文档"
          aria-label="新建文档"
          @click="openCreate('DOC')"
        >
          <FilePlus2 :size="14" />
        </button>
        <button
          type="button"
          class="nst-tool-btn"
          title="新建分组"
          aria-label="新建分组"
          @click="openCreate('GROUP')"
        >
          <FolderPlus :size="14" />
        </button>
        <button
          type="button"
          class="nst-tool-btn"
          title="新建外链"
          aria-label="新建外链"
          @click="openCreate('LINK')"
        >
          <Link2 :size="14" />
        </button>
        <button
          type="button"
          class="nst-tool-btn"
          :disabled="importing"
          title="导入 .md 文件"
          aria-label="导入 Markdown"
          @click="triggerImportMd"
        >
          <Upload :size="14" />
        </button>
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
    <div v-else-if="nodes.length === 0" class="nst-empty">
      <p>暂无目录内容</p>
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
          v-for="node in nodes"
          :key="node.id"
          :node="node"
          :level="0"
        />
      </ul>

      <!-- 拖拽到根目录末尾热区 -->
      <div
        v-if="ownerMode && draggedId"
        class="nst-root-drop"
        :class="{ 'is-active': rootEndHover }"
        @dragover="handleRootEndDragOver"
        @dragleave="handleRootEndDragLeave"
        @drop="handleRootEndDrop"
      >
        移至根目录末尾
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
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 0 6px 10px;
  margin-bottom: 6px;
  border-bottom: 1px solid var(--zg-border-subtle);
}

.nst-label {
  font-size: 12px;
  font-weight: 620;
  color: var(--zg-text-primary);
  letter-spacing: 0.02em;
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
