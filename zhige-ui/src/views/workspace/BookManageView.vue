<script setup lang="ts">
import { computed, h, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  NAlert,
  NButton,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NRadio,
  NRadioGroup,
  NSelect,
  NSwitch,
  NTabPane,
  NTabs,
  NTag,
  useDialog,
  useMessage,
  type FormInst,
  type FormItemRule,
  type FormRules,
} from 'naive-ui'
import {
  AlertTriangle,
  ArrowLeft,
  ChevronsDownUp,
  ChevronsUpDown,
  ExternalLink,
  Eye,
  FilePlus2,
  FolderPlus,
  FolderTree,
  Info,
  Link2,
  RefreshCw,
  Save,
  Settings,
  Trash2,
  Upload,
} from 'lucide-vue-next'
import WorkspaceLayout from '@/layouts/WorkspaceLayout.vue'
import DocTree from '@/components/tree/DocTree.vue'
import type { DocTreeMoveEvent } from '@/components/tree/treeContext'
import {
  createDocNode,
  deleteDocNode,
  getBookTree,
  importMarkdownNode,
  moveDocNode,
  updateDocNode,
} from '@/api/docTree'
import { ApiError } from '@/api/http'
import { deleteBook, getBook, updateBook } from '@/api/kb'
import {
  DOC_NODE_TYPE_LABELS,
  type DocNodeType,
  type DocTreeNode,
} from '@/types/doc'
import {
  BOOK_CATEGORY_LABELS,
  BOOK_CATEGORY_OPTIONS,
  BOOK_VISIBILITY_META,
  BOOK_VISIBILITY_ORDER,
  type BookCategory,
  type BookVisibility,
  type KbBook,
} from '@/types/kb'
import { countTreeNodes } from '@/utils/docTree'
import { toastError, toastSuccess } from '@/utils/feedback'
import { formatDateTime } from '@/utils/format'
import {
  BOOK_SLUG_REGEX,
  NODE_SLUG_REGEX,
  isSafeHttpUrl,
  isSafeMediaUrl,
} from '@/utils/kb'

const route = useRoute()
const router = useRouter()
const dialog = useDialog()
const message = useMessage()

const bookId = computed(() => String(route.params.bookId ?? ''))

const activeTab = ref<'tree' | 'settings'>('tree')
const loading = ref(false)
const loadError = ref('')
const book = ref<KbBook | null>(null)
const tree = ref<DocTreeNode[]>([])
const treeMoving = ref(false)
const docTreeRef = ref<InstanceType<typeof DocTree> | null>(null)
const coverPreviewFailed = ref(false)
const importInputRef = ref<HTMLInputElement | null>(null)
const importingMd = ref(false)

const treeStats = computed(() => countTreeNodes(tree.value))
const readerPath = computed(() =>
  book.value ? `/@${book.value.ownerUsername}/${book.value.slug}` : '',
)

// ============ 节点新建 / 编辑弹窗 ============
const nodeModalOpen = ref(false)
const nodeModalMode = ref<'create' | 'edit'>('create')
const nodeFormRef = ref<FormInst | null>(null)
const nodeSaving = ref(false)
const nodeModalError = ref('')
const targetParent = ref<DocTreeNode | null>(null)
const editingNode = ref<DocTreeNode | null>(null)

const nodeForm = reactive<{
  nodeType: DocNodeType
  title: string
  slug: string
  externalUrl: string
}>({
  nodeType: 'DOC',
  title: '',
  slug: '',
  externalUrl: '',
})

const nodeModalTitle = computed(() => {
  const typeLabel = DOC_NODE_TYPE_LABELS[nodeForm.nodeType]
  if (nodeModalMode.value === 'edit') {
    return `编辑${typeLabel}`
  }
  if (targetParent.value) {
    return `新建子${typeLabel}`
  }
  return `新建${typeLabel}`
})

const nodeTypeOptions: Array<{ label: string; value: DocNodeType }> = [
  { label: '文档（可撰写正文）', value: 'DOC' },
  { label: '分组（目录容器）', value: 'GROUP' },
  { label: '外链（外部跳转）', value: 'LINK' },
]

const nodeFormRules: FormRules = {
  title: [
    {
      required: true,
      message: '请输入标题',
      trigger: ['blur', 'input'],
      transform: (v: string) => v.trim(),
    },
    {
      max: 128,
      message: '标题最多 128 个字符',
      trigger: ['blur', 'input'],
    },
  ],
  slug: [
    {
      validator: (_rule: FormItemRule, value: string) => {
        const trimmed = value?.trim() ?? ''
        if (!trimmed) return true
        if (NODE_SLUG_REGEX.test(trimmed)) return true
        return new Error('留空自动生成；若填写需为 2–64 位字母、数字、_ 或 -')
      },
      trigger: ['blur', 'input'],
    },
  ],
  externalUrl: [
    {
      validator: (_rule: FormItemRule, value: string) => {
        if (nodeForm.nodeType !== 'LINK') return true
        const trimmed = value?.trim() ?? ''
        if (!trimmed) return new Error('外链节点必须填写目标地址')
        if (!isSafeHttpUrl(trimmed)) {
          return new Error('请输入以 http:// 或 https:// 开头的有效地址')
        }
        return true
      },
      trigger: ['blur', 'input'],
    },
  ],
}

// ============ 知识库设置表单 ============
const settingsFormRef = ref<FormInst | null>(null)
const settingsSaving = ref(false)
const settingsError = ref('')
const deletingBook = ref(false)

const settingsForm = reactive<{
  name: string
  slug: string
  description: string
  coverUrl: string
  category: BookCategory
  visibility: BookVisibility
  showInPlaza: boolean
  accessPassword: string
}>({
  name: '',
  slug: '',
  description: '',
  coverUrl: '',
  category: 'TECH',
  visibility: 'PRIVATE',
  showInPlaza: false,
  accessPassword: '',
})

const settingsSnapshot = ref('')

function serializeSettings(source: typeof settingsForm): string {
  return JSON.stringify({
    name: source.name.trim(),
    slug: source.slug.trim(),
    description: source.description.trim(),
    coverUrl: source.coverUrl.trim(),
    category: source.category,
    visibility: source.visibility,
    showInPlaza: source.visibility === 'PUBLIC' ? source.showInPlaza : false,
    accessPassword: source.visibility === 'PASSWORD' ? source.accessPassword.trim() : '',
  })
}

const isSettingsDirty = computed(() => serializeSettings(settingsForm) !== settingsSnapshot.value)

const previewSettingsPath = computed(() => {
  const username = book.value?.ownerUsername || 'username'
  const slug = settingsForm.slug.trim() || 'your-book-slug'
  return `/@${username}/${slug}`
})

const validCoverPreview = computed(() => {
  if (coverPreviewFailed.value) return ''
  return isSafeMediaUrl(settingsForm.coverUrl) ? settingsForm.coverUrl.trim() : ''
})

watch(
  () => settingsForm.coverUrl,
  () => {
    coverPreviewFailed.value = false
  },
)

const settingsRules: FormRules = {
  name: [
    {
      required: true,
      message: '知识库名称不能为空',
      trigger: ['blur', 'input'],
      transform: (v: string) => v.trim(),
    },
    {
      max: 100,
      message: '知识库名称最多 100 个字符',
      trigger: ['blur', 'input'],
    },
  ],
  slug: [
    {
      required: true,
      message: '路径标识不能为空',
      trigger: ['blur', 'input'],
      transform: (v: string) => v.trim(),
    },
    {
      validator: (_rule: FormItemRule, value: string) => {
        const trimmed = value?.trim() ?? ''
        if (!trimmed || BOOK_SLUG_REGEX.test(trimmed)) return true
        return new Error('仅支持 2–64 位字母、数字、下划线或连字符')
      },
      trigger: ['blur', 'input'],
    },
  ],
  description: [
    {
      max: 500,
      message: '简介最多 500 个字符',
      trigger: ['blur', 'input'],
    },
  ],
  coverUrl: [
    {
      max: 512,
      message: '封面地址过长',
      trigger: ['blur', 'input'],
    },
    {
      validator: (_rule: FormItemRule, value: string) => {
        const trimmed = value?.trim() ?? ''
        if (!trimmed || isSafeMediaUrl(trimmed)) return true
        return new Error('请输入以 http://、https:// 或 / 开头的有效地址')
      },
      trigger: ['blur', 'input'],
    },
  ],
  accessPassword: [
    {
      validator: (_rule: FormItemRule, value: string) => {
        if (settingsForm.visibility !== 'PASSWORD') return true
        const trimmed = value?.trim() ?? ''
        const alreadyHasPassword = Boolean(book.value?.hasAccessPassword)
        if (!trimmed) {
          return alreadyHasPassword ? true : new Error('首次开启加密访问时必须设置访问密码')
        }
        if (trimmed.length < 4 || trimmed.length > 64) {
          return new Error('访问密码长度需在 4–64 位之间')
        }
        return true
      },
      trigger: ['blur', 'input'],
    },
  ],
}

function syncSettingsFromBook(current: KbBook): void {
  settingsForm.name = current.name
  settingsForm.slug = current.slug
  settingsForm.description = current.description || ''
  settingsForm.coverUrl = current.coverUrl || ''
  settingsForm.category = current.category
  settingsForm.visibility = current.visibility
  settingsForm.showInPlaza = current.visibility === 'PUBLIC' ? current.showInPlaza : false
  settingsForm.accessPassword = ''
  settingsError.value = ''
  coverPreviewFailed.value = false
  settingsSnapshot.value = serializeSettings(settingsForm)
}

function handleSettingsVisibilityChange(next: BookVisibility): void {
  if (next !== 'PUBLIC') {
    settingsForm.showInPlaza = false
  }
  if (next !== 'PASSWORD') {
    settingsForm.accessPassword = ''
  }
}

async function loadAll(): Promise<void> {
  if (!bookId.value) return
  loading.value = true
  loadError.value = ''
  try {
    const [bookData, treeData] = await Promise.all([
      getBook(bookId.value),
      getBookTree(bookId.value),
    ])
    book.value = bookData
    tree.value = treeData
    syncSettingsFromBook(bookData)
  } catch (error: unknown) {
    loadError.value = error instanceof ApiError ? error.message : '加载知识库信息失败'
    book.value = null
    tree.value = []
  } finally {
    loading.value = false
  }
}

async function loadTreeOnly(): Promise<void> {
  if (!bookId.value) return
  try {
    const nextTree = await getBookTree(bookId.value)
    tree.value = nextTree
    if (book.value) {
      book.value.docCount = countTreeNodes(nextTree).docs
    }
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '刷新目录树失败')
  }
}

function triggerImportMd(): void {
  importInputRef.value?.click()
}

async function handleImportFileChange(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement | null
  const file = input?.files?.[0]
  if (input) input.value = ''
  if (!file || !bookId.value) return

  if (!/\.(md|markdown)$/i.test(file.name)) {
    toastError('仅支持导入 .md 或 .markdown 文件')
    return
  }

  importingMd.value = true
  try {
    const created = await importMarkdownNode(bookId.value, file)
    await loadTreeOnly()
    const targetPath = `/workspace/books/${bookId.value}/docs/${created.id}/edit`
    message.success(
      () =>
        h('span', { class: 'inline-flex items-center gap-2' }, [
          `已导入「${created.title}」为草稿`,
          h(
            NButton,
            {
              text: true,
              type: 'primary',
              size: 'small',
              onClick: () => {
                void router.push(targetPath)
              },
            },
            { default: () => '立即编辑' },
          ),
        ]),
      { duration: 6000 },
    )
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '导入 Markdown 文件失败')
  } finally {
    importingMd.value = false
  }
}

function openCreateNodeModal(parent: DocTreeNode | null, nodeType: DocNodeType): void {
  nodeModalMode.value = 'create'
  targetParent.value = parent
  editingNode.value = null
  nodeForm.nodeType = nodeType
  nodeForm.title = ''
  nodeForm.slug = ''
  nodeForm.externalUrl = ''
  nodeModalError.value = ''
  nodeModalOpen.value = true
}

function openEditNodeModal(node: DocTreeNode): void {
  nodeModalMode.value = 'edit'
  targetParent.value = null
  editingNode.value = node
  nodeForm.nodeType = node.nodeType
  nodeForm.title = node.title
  nodeForm.slug = node.slug || ''
  nodeForm.externalUrl = node.externalUrl || ''
  nodeModalError.value = ''
  nodeModalOpen.value = true
}

async function handleNodeSubmit(): Promise<void> {
  nodeModalError.value = ''
  try {
    await nodeFormRef.value?.validate()
  } catch {
    return
  }

  nodeSaving.value = true
  try {
    const trimmedSlug = nodeForm.slug.trim()
    const trimmedUrl = nodeForm.externalUrl.trim()

    if (nodeModalMode.value === 'create') {
      await createDocNode(bookId.value, {
        parentId: targetParent.value ? targetParent.value.id : '0',
        nodeType: nodeForm.nodeType,
        title: nodeForm.title.trim(),
        slug: trimmedSlug || undefined,
        externalUrl: nodeForm.nodeType === 'LINK' ? trimmedUrl : undefined,
      })
      const parentIdToExpand = targetParent.value?.id
      nodeModalOpen.value = false
      toastSuccess(`已创建${DOC_NODE_TYPE_LABELS[nodeForm.nodeType]}「${nodeForm.title.trim()}」`)
      await loadTreeOnly()
      if (parentIdToExpand) {
        docTreeRef.value?.expandNode(parentIdToExpand)
      }
    } else if (editingNode.value) {
      await updateDocNode(bookId.value, editingNode.value.id, {
        title: nodeForm.title.trim(),
        slug: trimmedSlug || undefined,
        externalUrl: editingNode.value.nodeType === 'LINK' ? trimmedUrl : undefined,
      })
      nodeModalOpen.value = false
      toastSuccess('节点信息已更新')
      await loadTreeOnly()
    }
  } catch (error: unknown) {
    nodeModalError.value = error instanceof ApiError ? error.message : '操作失败，请稍后重试'
  } finally {
    nodeSaving.value = false
  }
}

async function handleMoveNode(payload: DocTreeMoveEvent): Promise<void> {
  if (treeMoving.value) return
  treeMoving.value = true
  try {
    const updatedTree = await moveDocNode(bookId.value, payload.nodeId, {
      targetParentId: payload.targetParentId,
      targetIndex: payload.targetIndex,
    })
    if (Array.isArray(updatedTree)) {
      tree.value = updatedTree
      if (book.value) {
        book.value.docCount = countTreeNodes(updatedTree).docs
      }
    } else {
      await loadTreeOnly()
    }
    toastSuccess('目录顺序已更新')
  } catch (error: unknown) {
    toastError(error instanceof ApiError ? error.message : '移动节点失败，请稍后重试')
    await loadTreeOnly()
  } finally {
    treeMoving.value = false
  }
}

function confirmDeleteNode(node: DocTreeNode): void {
  const childCount = node.children?.length ?? 0
  const tip =
    childCount > 0
      ? `该节点下包含 ${childCount} 个子项，删除后将连同全部子孙节点一并移入回收站（30 天内可恢复）。`
      : '删除后该节点将移入回收站，可在 30 天内恢复。'

  dialog.warning({
    title: `移入回收站：「${node.title}」？`,
    content: tip,
    positiveText: '移入回收站',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        await deleteDocNode(bookId.value, node.id)
        toastSuccess(`已将「${node.title}」移入回收站`)
        await loadTreeOnly()
      } catch (error: unknown) {
        toastError(error instanceof ApiError ? error.message : '删除失败，请稍后重试')
      }
    },
  })
}

async function handleSaveSettings(): Promise<void> {
  if (!book.value) return
  settingsError.value = ''
  try {
    await settingsFormRef.value?.validate()
  } catch {
    return
  }

  const trimmedPassword = settingsForm.accessPassword.trim()
  settingsSaving.value = true
  try {
    const updated = await updateBook(book.value.id, {
      name: settingsForm.name.trim(),
      slug: settingsForm.slug.trim(),
      description: settingsForm.description.trim(),
      coverUrl: settingsForm.coverUrl.trim(),
      category: settingsForm.category,
      visibility: settingsForm.visibility,
      showInPlaza: settingsForm.visibility === 'PUBLIC' ? settingsForm.showInPlaza : false,
      ...(settingsForm.visibility === 'PASSWORD' && trimmedPassword
        ? { accessPassword: trimmedPassword }
        : {}),
    })
    book.value = updated
    syncSettingsFromBook(updated)
    toastSuccess(
      settingsForm.visibility === 'PASSWORD' && trimmedPassword
        ? '知识库设置已保存，旧访客访问令牌已失效'
        : '知识库设置已保存',
    )
  } catch (error: unknown) {
    settingsError.value = error instanceof ApiError ? error.message : '保存设置失败，请稍后重试'
  } finally {
    settingsSaving.value = false
  }
}

function handleDeleteBook(): void {
  if (!book.value) return
  const current = book.value
  dialog.warning({
    title: `确认将「${current.name}」移入回收站？`,
    content:
      '知识库及其下属文档将被移入回收站，可在 30 天内恢复；期间外部读者无法访问且检索索引将同步移除。',
    positiveText: '移入回收站',
    negativeText: '取消',
    onPositiveClick: async () => {
      deletingBook.value = true
      try {
        await deleteBook(current.id)
        toastSuccess(`知识库「${current.name}」已移入回收站`)
        await router.push('/workspace')
      } catch (error: unknown) {
        toastError(error instanceof ApiError ? error.message : '删除失败，请稍后重试')
      } finally {
        deletingBook.value = false
      }
    },
  })
}

watch(
  bookId,
  () => {
    void loadAll()
  },
  { immediate: true },
)
</script>

<template>
  <WorkspaceLayout
    :title="book?.name || '知识库管理'"
    :subtitle="book ? `/@${book.ownerUsername}/${book.slug}` : '加载中…'"
  >
    <template #header-actions>
      <RouterLink v-if="book" :to="readerPath">
        <NButton size="small" secondary>
          <template #icon><Eye :size="14" /></template>
          去阅读站查看
        </NButton>
      </RouterLink>
    </template>

    <!-- 加载骨架 -->
    <div v-if="loading && !book" class="space-y-4 animate-pulse">
      <div class="h-[88px] rounded-card border border-line bg-subtle" />
      <div class="h-[340px] rounded-card border border-line bg-subtle" />
    </div>

    <!-- 加载错误（如 404 / 403） -->
    <div
      v-else-if="loadError && !book"
      class="flex flex-col items-center justify-center rounded-card border border-dashed border-line-strong bg-subtle px-6 py-20 text-center"
    >
      <AlertTriangle :size="26" class="text-[var(--zg-status-err)]" />
      <h2 class="mt-3 text-[16px] font-semibold text-ink-primary">无法加载该知识库</h2>
      <p class="mt-1.5 max-w-[380px] text-[13.5px] text-ink-muted">{{ loadError }}</p>
      <div class="mt-5 flex items-center gap-2">
        <RouterLink to="/workspace">
          <NButton secondary>
            <template #icon><ArrowLeft :size="14" /></template>
            返回我的知识库
          </NButton>
        </RouterLink>
        <NButton type="primary" @click="loadAll">重试</NButton>
      </div>
    </div>

    <!-- 主内容 -->
    <div v-else-if="book" class="space-y-5">
      <!-- 顶部信息概览带 -->
      <div class="rounded-card border border-line bg-elevated px-5 py-4 shadow-soft">
        <div class="flex flex-col gap-3 md:flex-row md:items-center md:justify-between">
          <div class="min-w-0">
            <div class="flex items-center gap-1.5 text-[12px] text-ink-muted">
              <RouterLink to="/workspace" class="transition-colors hover:text-ink-primary">
                我的知识库
              </RouterLink>
              <span class="text-ink-faint">/</span>
              <span class="truncate font-mono text-ink-faint">
                /@{{ book.ownerUsername }}/{{ book.slug }}
              </span>
            </div>

            <div class="mt-1.5 flex flex-wrap items-center gap-2">
              <h2 class="truncate text-[18px] font-semibold tracking-tight text-ink-primary">
                {{ book.name }}
              </h2>
              <NTag
                :type="BOOK_VISIBILITY_META[book.visibility].tagType"
                size="small"
                :bordered="false"
              >
                {{ BOOK_VISIBILITY_META[book.visibility].label }}
              </NTag>
              <span class="rounded-full bg-muted px-2 py-0.5 text-[11px] font-medium text-ink-secondary">
                {{ BOOK_CATEGORY_LABELS[book.category] || '其他' }}
              </span>
              <NTag
                v-if="book.visibility === 'PUBLIC' && book.showInPlaza"
                size="small"
                type="info"
                :bordered="false"
              >
                广场展示
              </NTag>
              <NTag
                v-if="book.auditStatus === 'TAKEDOWN'"
                size="small"
                type="error"
                :bordered="false"
              >
                违规下架
              </NTag>
            </div>

            <p class="mt-1.5 text-[12px] text-ink-muted">
              {{ treeStats.docs }} 篇文档（{{ treeStats.publishedDocs }} 篇已发布） ·
              {{ treeStats.groups }} 个分组 ·
              {{ treeStats.links }} 条外链
            </p>
          </div>

          <div class="flex shrink-0 flex-wrap items-center gap-2">
            <NButton
              type="primary"
              size="small"
              @click="openCreateNodeModal(null, 'DOC')"
            >
              <template #icon><FilePlus2 :size="14" /></template>
              新建文档
            </NButton>
            <NButton
              secondary
              size="small"
              :loading="importingMd"
              @click="triggerImportMd"
            >
              <template #icon><Upload :size="14" /></template>
              导入 .md
            </NButton>
            <NButton
              secondary
              size="small"
              @click="openCreateNodeModal(null, 'GROUP')"
            >
              <template #icon><FolderPlus :size="14" /></template>
              新建分组
            </NButton>
            <NButton
              secondary
              size="small"
              @click="openCreateNodeModal(null, 'LINK')"
            >
              <template #icon><Link2 :size="14" /></template>
              新建外链
            </NButton>
            <input
              ref="importInputRef"
              type="file"
              accept=".md,.markdown,text/markdown"
              class="hidden"
              @change="handleImportFileChange"
            />
          </div>
        </div>
      </div>

      <!-- 双页签：目录结构 / 知识库设置 -->
      <NTabs v-model:value="activeTab" type="line" animated>
        <!-- 目录结构 -->
        <NTabPane name="tree">
          <template #tab>
            <span class="inline-flex items-center gap-1.5">
              <FolderTree :size="14.5" />
              目录结构
            </span>
          </template>

          <div class="space-y-4 pt-1">
            <!-- 操作提示条 -->
            <div class="flex flex-col gap-2.5 rounded-control border border-line bg-subtle px-3.5 py-2.5 text-[12.5px] text-ink-secondary sm:flex-row sm:items-center sm:justify-between">
              <div class="flex items-start gap-2 sm:items-center">
                <Info :size="14" class="mt-0.5 shrink-0 text-accent-text sm:mt-0" />
                <span>
                  拖拽行调整排序与层级：悬停行<strong>上沿</strong>插入上方、<strong>中部</strong>移入子级、<strong>下沿</strong>插入下方（最大 4 级，外链不可作父级）。
                </span>
              </div>
              <div class="flex shrink-0 items-center gap-3 pl-6 text-[11.5px] text-ink-muted sm:pl-0">
                <span class="inline-flex items-center gap-1">
                  <span class="h-[5.5px] w-[5.5px] rounded-full bg-[var(--zg-accent)]" />
                  已发布
                </span>
                <span class="inline-flex items-center gap-1">
                  <span class="h-[5.5px] w-[5.5px] rounded-full bg-[var(--zg-status-warn)]" />
                  有改动
                </span>
                <span class="inline-flex items-center gap-1">
                  <span class="h-[5.5px] w-[5.5px] rounded-full bg-[var(--zg-text-faint)]" />
                  草稿
                </span>
              </div>
            </div>

            <!-- 目录树主卡片 -->
            <section class="rounded-card border border-line bg-elevated p-4 shadow-soft sm:p-5">
              <div class="mb-3.5 flex flex-wrap items-center justify-between gap-2 border-b border-line-subtle pb-3">
                <div class="flex items-center gap-2">
                  <span class="text-[13.5px] font-semibold text-ink-primary">目录大纲</span>
                  <span class="rounded bg-muted px-1.5 py-0.5 font-mono text-[11px] text-ink-faint">
                    共 {{ treeStats.total }} 项
                  </span>
                  <span v-if="treeMoving" class="text-[12px] text-accent-text">正在保存排序…</span>
                </div>

                <div class="flex items-center gap-1.5">
                  <NButton
                    size="tiny"
                    quaternary
                    :disabled="tree.length === 0"
                    @click="docTreeRef?.expandAll()"
                  >
                    <template #icon><ChevronsUpDown :size="13" /></template>
                    展开全部
                  </NButton>
                  <NButton
                    size="tiny"
                    quaternary
                    :disabled="tree.length === 0"
                    @click="docTreeRef?.collapseAll()"
                  >
                    <template #icon><ChevronsDownUp :size="13" /></template>
                    收起全部
                  </NButton>
                  <NButton
                    size="tiny"
                    quaternary
                    @click="loadTreeOnly"
                  >
                    <template #icon><RefreshCw :size="12.5" /></template>
                    刷新
                  </NButton>
                </div>
              </div>

              <DocTree
                ref="docTreeRef"
                :book-id="book.id"
                :nodes="tree"
                :moving="treeMoving"
                @add-child="({ parent, nodeType }) => openCreateNodeModal(parent, nodeType)"
                @edit-node="openEditNodeModal"
                @delete-node="confirmDeleteNode"
                @move-node="handleMoveNode"
              />
            </section>
          </div>
        </NTabPane>

        <!-- 知识库设置 -->
        <NTabPane name="settings">
          <template #tab>
            <span class="inline-flex items-center gap-1.5">
              <Settings :size="14.5" />
              知识库设置
            </span>
          </template>

          <div class="max-w-[760px] space-y-6 pt-1">
            <section class="rounded-card border border-line bg-elevated p-6 shadow-soft">
              <div class="border-b border-line-subtle pb-4">
                <h3 class="text-[15.5px] font-semibold tracking-tight text-ink-primary">
                  基本信息与访问权限
                </h3>
                <p class="mt-0.5 text-[12.5px] text-ink-muted">
                  最近更新于 {{ formatDateTime(book.updatedAt) }}。
                </p>
              </div>

              <NAlert
                v-if="settingsError"
                type="error"
                :show-icon="true"
                closable
                class="mt-4"
                @close="settingsError = ''"
              >
                {{ settingsError }}
              </NAlert>

              <NForm
                ref="settingsFormRef"
                :model="settingsForm"
                :rules="settingsRules"
                :show-require-mark="false"
                label-placement="top"
                class="mt-5"
                @submit.prevent="handleSaveSettings"
              >
                <div class="grid gap-x-4 sm:grid-cols-2">
                  <NFormItem path="name" label="知识库名称">
                    <NInput
                      v-model:value="settingsForm.name"
                      placeholder="输入知识库名称"
                      maxlength="100"
                      show-count
                      :disabled="settingsSaving"
                    />
                  </NFormItem>

                  <NFormItem path="category" label="内容分类">
                    <NSelect
                      v-model:value="settingsForm.category"
                      :options="BOOK_CATEGORY_OPTIONS"
                      :disabled="settingsSaving"
                    />
                  </NFormItem>
                </div>

                <NFormItem path="slug" label="访问路径标识（Slug）">
                  <div class="w-full">
                    <NInput
                      v-model:value="settingsForm.slug"
                      placeholder="例如：spring-boot-notes"
                      maxlength="64"
                      :disabled="settingsSaving"
                    />
                    <div class="mt-1 flex items-center gap-2 text-[11.5px] text-ink-faint">
                      <span class="truncate font-mono">{{ previewSettingsPath }}</span>
                      <RouterLink
                        :to="readerPath"
                        class="inline-flex shrink-0 items-center gap-0.5 text-accent-text hover:text-accent-hover"
                      >
                        当前地址
                        <ExternalLink :size="11" />
                      </RouterLink>
                    </div>
                  </div>
                </NFormItem>

                <NFormItem path="description" label="简介">
                  <NInput
                    v-model:value="settingsForm.description"
                    type="textarea"
                    placeholder="简单介绍该知识库的内容范围"
                    :autosize="{ minRows: 3, maxRows: 5 }"
                    maxlength="500"
                    show-count
                    :disabled="settingsSaving"
                  />
                </NFormItem>

                <NFormItem path="coverUrl" label="封面图地址（URL，可选）">
                  <div class="w-full space-y-2">
                    <NInput
                      v-model:value="settingsForm.coverUrl"
                      placeholder="https://example.com/cover.png"
                      clearable
                      :disabled="settingsSaving"
                    />
                    <div
                      v-if="validCoverPreview"
                      class="h-28 w-full max-w-[320px] overflow-hidden rounded-control border border-line bg-subtle"
                    >
                      <img
                        :src="validCoverPreview"
                        alt="封面预览"
                        class="h-full w-full object-cover"
                        @error="coverPreviewFailed = true"
                      />
                    </div>
                  </div>
                </NFormItem>

                <NFormItem path="visibility" label="可见范围">
                  <NRadioGroup
                    v-model:value="settingsForm.visibility"
                    :disabled="settingsSaving"
                    class="w-full"
                    @update:value="handleSettingsVisibilityChange"
                  >
                    <div class="grid gap-2.5 sm:grid-cols-3">
                      <label
                        v-for="vis in BOOK_VISIBILITY_ORDER"
                        :key="vis"
                        class="flex cursor-pointer flex-col gap-1 rounded-control border p-3 transition-colors"
                        :class="
                          settingsForm.visibility === vis
                            ? 'border-[var(--zg-accent)] bg-accent-soft'
                            : 'border-line bg-subtle hover:border-line-strong'
                        "
                      >
                        <NRadio :value="vis">
                          <span class="text-[13px] font-medium text-ink-primary">
                            {{ BOOK_VISIBILITY_META[vis].label }}
                          </span>
                        </NRadio>
                        <span class="pl-6 text-[11.5px] leading-[1.4] text-ink-muted">
                          {{ BOOK_VISIBILITY_META[vis].description }}
                        </span>
                      </label>
                    </div>
                  </NRadioGroup>
                </NFormItem>

                <div
                  v-if="settingsForm.visibility === 'PUBLIC'"
                  class="mb-5 flex items-center justify-between gap-4 rounded-control border border-line bg-subtle px-4 py-3"
                >
                  <div>
                    <div class="text-[13.5px] font-medium text-ink-primary">展示在发现广场</div>
                    <div class="mt-0.5 text-[12px] text-ink-muted">
                      开启后可在发现广场被检索与推荐，关闭后仅持有链接者可浏览。
                    </div>
                  </div>
                  <NSwitch v-model:value="settingsForm.showInPlaza" :disabled="settingsSaving" />
                </div>

                <NFormItem
                  v-if="settingsForm.visibility === 'PASSWORD'"
                  path="accessPassword"
                  label="访问密码"
                >
                  <div class="w-full">
                    <NInput
                      v-model:value="settingsForm.accessPassword"
                      type="password"
                      show-password-on="click"
                      :placeholder="
                        book.hasAccessPassword
                          ? '留空保持原密码；输入新密码将覆盖旧密码'
                          : '请设置 4–64 位访问密码'
                      "
                      :disabled="settingsSaving"
                      :input-props="{ autocomplete: 'new-password' }"
                    />
                    <p class="mt-1.5 text-[12px] text-ink-muted">
                      {{
                        book.hasAccessPassword
                          ? '留空保持原密码；修改访问密码将立即令旧访客会话失效。'
                          : '开启加密访问后，访客需输入正确密码获取短期访问令牌（修改密码可立即令旧令牌失效）。'
                      }}
                    </p>
                  </div>
                </NFormItem>

                <div class="flex flex-col gap-3 border-t border-line-subtle pt-4 sm:flex-row sm:items-center sm:justify-between">
                  <span class="text-[12px] text-ink-faint">
                    全站视觉与排版由平台统一维护，保障一致的高质感阅读体验。
                  </span>
                  <div class="flex items-center gap-2">
                    <NButton
                      secondary
                      :disabled="!isSettingsDirty || settingsSaving"
                      @click="syncSettingsFromBook(book)"
                    >
                      还原
                    </NButton>
                    <NButton
                      type="primary"
                      attr-type="submit"
                      :loading="settingsSaving"
                      :disabled="!isSettingsDirty"
                    >
                      <template #icon><Save :size="14.5" /></template>
                      保存设置
                    </NButton>
                  </div>
                </div>
              </NForm>
            </section>

            <!-- 危险操作区 -->
            <section class="rounded-card border border-[var(--zg-callout-danger-border)] bg-[var(--zg-callout-danger-bg)] p-5">
              <div class="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
                <div>
                  <h3 class="text-[14.5px] font-semibold text-[var(--zg-callout-danger-title)]">
                    危险区域
                  </h3>
                  <p class="mt-1 text-[12.5px] leading-[1.55] text-ink-secondary">
                    将知识库移入回收站后，下属文档将一并隐藏并从检索中移除，30 天内可随时在回收站恢复。
                  </p>
                </div>
                <NButton
                  type="error"
                  secondary
                  :loading="deletingBook"
                  class="shrink-0"
                  @click="handleDeleteBook"
                >
                  <template #icon><Trash2 :size="14" /></template>
                  移入回收站
                </NButton>
              </div>
            </section>
          </div>
        </NTabPane>
      </NTabs>
    </div>

    <!-- 新建 / 编辑目录节点弹窗 -->
    <NModal
      v-model:show="nodeModalOpen"
      preset="card"
      :title="nodeModalTitle"
      :bordered="false"
      class="w-full max-w-[460px]"
      :mask-closable="!nodeSaving"
      :closable="!nodeSaving"
    >
      <div
        v-if="nodeModalMode === 'create'"
        class="mb-4 rounded-control border border-line-subtle bg-subtle px-3 py-2 text-[12px] text-ink-secondary"
      >
        创建位置：
        <strong class="font-medium text-ink-primary">
          {{ targetParent ? `${targetParent.title}（第 ${targetParent.depth + 1} 级）` : '根目录（第 1 级）' }}
        </strong>
      </div>

      <NAlert
        v-if="nodeModalError"
        type="error"
        :show-icon="true"
        closable
        class="mb-4"
        @close="nodeModalError = ''"
      >
        {{ nodeModalError }}
      </NAlert>

      <NForm
        ref="nodeFormRef"
        :model="nodeForm"
        :rules="nodeFormRules"
        :show-require-mark="false"
        label-placement="top"
        @submit.prevent="handleNodeSubmit"
      >
        <NFormItem v-if="nodeModalMode === 'create'" path="nodeType" label="节点类型">
          <NSelect
            v-model:value="nodeForm.nodeType"
            :options="nodeTypeOptions"
            :disabled="nodeSaving"
          />
        </NFormItem>

        <NFormItem path="title" label="标题">
          <NInput
            v-model:value="nodeForm.title"
            :placeholder="
              nodeForm.nodeType === 'DOC'
                ? '例如：快速上手指南'
                : nodeForm.nodeType === 'GROUP'
                  ? '例如：核心概念'
                  : '例如：官方文档参考'
            "
            maxlength="128"
            show-count
            :disabled="nodeSaving"
          />
        </NFormItem>

        <NFormItem path="slug" label="路径标识（Slug，可选）">
          <NInput
            v-model:value="nodeForm.slug"
            placeholder="留空自动生成；仅支持字母、数字、- 和 _"
            maxlength="64"
            :disabled="nodeSaving"
          />
        </NFormItem>

        <NFormItem v-if="nodeForm.nodeType === 'LINK'" path="externalUrl" label="外部链接地址">
          <NInput
            v-model:value="nodeForm.externalUrl"
            placeholder="https://example.com/docs"
            maxlength="512"
            :disabled="nodeSaving"
          />
        </NFormItem>

        <div class="flex items-center justify-end gap-2 pt-2">
          <NButton secondary :disabled="nodeSaving" @click="nodeModalOpen = false">
            取消
          </NButton>
          <NButton type="primary" attr-type="submit" :loading="nodeSaving">
            {{ nodeModalMode === 'create' ? '确认创建' : '保存修改' }}
          </NButton>
        </div>
      </NForm>
    </NModal>
  </WorkspaceLayout>
</template>
