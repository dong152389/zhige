<script setup lang="ts">
/**
 * 知阁 Notion 风格 Tiptap v3 块级可视化 Markdown 编辑器主组件。
 * 提供：
 * - 顶部轻量工具栏（撤销/重做、常用块快捷插入下拉、图片上传按钮）；
 * - 光标进入表格时自动展示的表格行列操作微条；
 * - 居中单栏编辑画布（复用 `.reader-prose` 与双主题 tokens.css）；
 * - `/` 斜杠命令浮层菜单、选中文本悬浮气泡工具条；
 * - 图片粘贴/拖拽/点击上传（复用 `@/api/file` `uploadImage`，严禁 SVG）；
 * - 外部 `modelValue` 与内部 Markdown 双向同步（比对 `lastEmittedMarkdown` 避免光标跳动）。
 */
import { computed, onBeforeUnmount, ref, watch, type Component } from 'vue'
import type { Editor as CoreEditor } from '@tiptap/core'
import { EditorContent, useEditor } from '@tiptap/vue-3'
import { NPopover } from 'naive-ui'
import {
  AlignCenter,
  BookOpen,
  ChevronDown,
  ChevronRightSquare,
  Code2,
  Columns2,
  FileWarning,
  Image,
  ImagePlus,
  Info,
  Layers,
  LayoutGrid,
  Lightbulb,
  Loader2,
  NotebookPen,
  Redo2,
  Rows2,
  Sigma,
  Sparkles,
  Table2,
  Trash2,
  TriangleAlert,
  Undo2,
  Workflow,
} from 'lucide-vue-next'
import { uploadImage } from '@/api/file'
import { ApiError } from '@/api/http'
import { toastError, toastSuccess, toastWarning } from '@/utils/feedback'
import '@/styles/visual-editor.css'
import {
  DEFAULT_CARD_IMG_LIST_MARKDOWN,
  DEFAULT_CARD_LIST_MARKDOWN,
  DEFAULT_CODE_GROUP_MARKDOWN,
  MERMAID_TEMPLATES,
  isAllowedImageMime,
} from './tiptap/constants'
import { createZhigeExtensions } from './tiptap/extensions'
import { createZhigeNodeViews } from './tiptap/nodeViews'
import SlashCommandMenu from './tiptap/SlashCommandMenu.vue'
import EditorBubbleMenu from './tiptap/EditorBubbleMenu.vue'

const props = withDefaults(
  defineProps<{
    /** 双向绑定的 Markdown 源码 */
    modelValue: string
    /** 空文档占位提示文案 */
    placeholder?: string
  }>(),
  {
    placeholder: '输入正文内容，或键入 / 插入标题、提示框、代码块、图表与公式…',
  },
)

const emit = defineEmits<{
  /** 文档变更后回传最新 Markdown 字符串 */
  (e: 'update:modelValue', value: string): void
  /** 用户按下 Cmd/Ctrl+S 请求保存 */
  (e: 'save'): void
}>()

/** 最近一次向父组件发射的 Markdown 字符串（用于防止外部回流触发 setContent 重置光标） */
let lastEmittedMarkdown = props.modelValue ?? ''
/** 初始化编辑器时的 Markdown 快照（用于校验 setup 至 onMounted 期间是否发生外部更新） */
const initialMarkdown = props.modelValue ?? ''
/** 是否正在应用外部传入的内容（防止 setContent 期间误触发 update:modelValue） */
let isApplyingExternalContent = false

/** 隐藏图片文件选择框引用 */
const fileInputRef = ref<HTMLInputElement | null>(null)
/** 斜杠菜单组件实例引用 */
const slashMenuRef = ref<InstanceType<typeof SlashCommandMenu> | null>(null)

/** 斜杠命令菜单状态 */
const slashOpen = ref(false)
const slashQuery = ref('')
const slashRange = ref<{ from: number; to: number } | null>(null)
const slashCoords = ref<{ left: number; top: number; bottom: number } | null>(null)

/** 图片上传状态 */
const uploadingCount = ref(0)
const uploadingLabel = ref('')

/** 顶部工具栏分组插入弹窗的分组标识 */
type InsertPopoverGroup = 'callout' | 'code' | 'layout'

/** 顶部工具栏分组插入项定义 */
interface ToolbarInsertItem {
  /** 插入项唯一键 */
  key: string
  /** 简洁中文标题 */
  label: string
  /** 一句话说明 */
  desc: string
  /** 图标组件 */
  icon: Component
  /** 图标徽标强调色 CSS 变量或色值 */
  tone: string
}

/** 当前展开的顶部插入分组弹窗标识（同一时间仅展开一个） */
const activeInsertMenu = ref<InsertPopoverGroup | null>(null)

/** 「提示框」分组插入面板选项（2×3 彩色语义网格） */
const CALLOUT_INSERT_ITEMS: ToolbarInsertItem[] = [
  {
    key: 'callout-tip',
    label: '技巧',
    desc: '最佳实践与建议',
    icon: Lightbulb,
    tone: 'var(--zg-palette-green)',
  },
  {
    key: 'callout-info',
    label: '说明',
    desc: '背景补充与注释',
    icon: Info,
    tone: 'var(--zg-palette-blue)',
  },
  {
    key: 'callout-note',
    label: '笔记',
    desc: '要点沉淀与记录',
    icon: NotebookPen,
    tone: 'var(--zg-palette-purple)',
  },
  {
    key: 'callout-warning',
    label: '注意',
    desc: '需留意的细节',
    icon: TriangleAlert,
    tone: 'var(--zg-palette-orange)',
  },
  {
    key: 'callout-danger',
    label: '警告',
    desc: '风险与避坑提醒',
    icon: FileWarning,
    tone: 'var(--zg-palette-red)',
  },
  {
    key: 'callout-custom',
    label: '自定义',
    desc: '自选色板与图标',
    icon: Sparkles,
    tone: 'var(--zg-palette-cyan)',
  },
]

/** 纯背景无标题信息框快捷配色定义 */
interface PlainCalloutColorPreset {
  /** 色板名称（写入 Markdown 如 `::: purple`） */
  color: string
  /** 简短中文色名 */
  label: string
}

/** 「纯背景色块（无标题无图标）」一键插入色板列表 */
const PLAIN_CALLOUT_COLORS: PlainCalloutColorPreset[] = [
  { color: 'purple', label: '紫罗兰' },
  { color: 'blue', label: '钴蓝' },
  { color: 'green', label: '翠绿' },
  { color: 'orange', label: '琥珀' },
  { color: 'red', label: '绯红' },
  { color: 'cyan', label: '湖青' },
  { color: 'pink', label: '玫粉' },
  { color: 'gray', label: '石板灰' },
]

/** 「代码与图表」分组插入面板选项（2×2 网格） */
const CODE_INSERT_ITEMS: ToolbarInsertItem[] = [
  {
    key: 'code-block',
    label: '增强代码块',
    desc: '语法高亮、文件名与行高亮',
    icon: Code2,
    tone: 'var(--zg-accent)',
  },
  {
    key: 'code-group',
    label: '多标签代码组',
    desc: '选项卡切换多段代码',
    icon: Layers,
    tone: 'var(--zg-palette-blue)',
  },
  {
    key: 'mermaid',
    label: 'Mermaid 图表',
    desc: '流程、时序与状态图',
    icon: Workflow,
    tone: 'var(--zg-palette-green)',
  },
  {
    key: 'math-block',
    label: '块级公式',
    desc: 'KaTeX 独立数学公式',
    icon: Sigma,
    tone: 'var(--zg-palette-purple)',
  },
]

/** 「排版组件」分组插入面板选项（2×3 网格） */
const LAYOUT_INSERT_ITEMS: ToolbarInsertItem[] = [
  {
    key: 'table',
    label: '表格',
    desc: '插入 3×3 数据表格',
    icon: Table2,
    tone: 'var(--zg-accent)',
  },
  {
    key: 'details',
    label: '折叠详情',
    desc: '可展开收起的区块',
    icon: ChevronRightSquare,
    tone: 'var(--zg-palette-blue)',
  },
  {
    key: 'theorem',
    label: '定理块',
    desc: '学术定义、命题或结论',
    icon: BookOpen,
    tone: 'var(--zg-palette-purple)',
  },
  {
    key: 'align-center',
    label: '对齐容器',
    desc: '居中、左右或两端对齐',
    icon: AlignCenter,
    tone: 'var(--zg-palette-gray)',
  },
  {
    key: 'card-list',
    label: '卡片列表',
    desc: '导航与链接卡片网格',
    icon: LayoutGrid,
    tone: 'var(--zg-palette-orange)',
  },
  {
    key: 'card-img-list',
    label: '图文卡片',
    desc: '带封面图的画廊卡片',
    icon: Image,
    tone: 'var(--zg-palette-pink)',
  },
]

/**
 * 同步指定分组插入弹窗的显示状态，确保同一时刻最多展开一个面板。
 *
 * @param group 分组标识
 * @param visible 目标展开状态
 */
function handleInsertPopoverShow(group: InsertPopoverGroup, visible: boolean): void {
  if (visible) {
    activeInsertMenu.value = group
  } else if (activeInsertMenu.value === group) {
    activeInsertMenu.value = null
  }
}

/**
 * 关闭 `/` 斜杠菜单并重置状态。
 */
function closeSlashMenu(): void {
  slashOpen.value = false
  slashQuery.value = ''
  slashRange.value = null
  slashCoords.value = null
}

/**
 * 基于当前光标位置检测是否处于 `/` 斜杠命令触发上下文，并更新浮层坐标与搜索词。
 *
 * @param instance Tiptap 编辑器实例
 */
function updateSlashMenuState(instance: CoreEditor): void {
  const { state, view } = instance
  const { selection } = state
  if (!selection.empty || !instance.isEditable) {
    closeSlashMenu()
    return
  }

  const { $from } = selection
  if (!$from.parent.isTextblock || $from.parent.type.name === 'codeBlock') {
    closeSlashMenu()
    return
  }

  // 在行内代码 mark 内不触发斜杠命令
  const marks = $from.marks()
  if (marks.some((mark) => mark.type.name === 'code')) {
    closeSlashMenu()
    return
  }

  const textBefore = $from.parent.textBetween(0, $from.parentOffset, '\u0000', '\u0000')
  const match = textBefore.match(/(?:^|\s)\/([^\s/]{0,24})$/)
  if (!match) {
    closeSlashMenu()
    return
  }

  const query = match[1] ?? ''
  const slashOffsetInText = match[0].lastIndexOf('/')
  const from = selection.from - (match[0].length - slashOffsetInText)
  const to = selection.from

  try {
    const coords = view.coordsAtPos(from)
    slashRange.value = { from, to }
    slashQuery.value = query
    slashCoords.value = {
      left: coords.left,
      top: coords.top,
      bottom: coords.bottom,
    }
    slashOpen.value = true
  } catch {
    closeSlashMenu()
  }
}

/**
 * 从剪贴板或拖拽文件列表中筛选图片并依次上传插入。
 *
 * @param files 文件数组
 * @param insertPos 可选拖拽目标文档位置
 */
async function handleUploadImageFiles(files: File[], insertPos?: number): Promise<void> {
  const activeEditor = editor.value
  if (!activeEditor || files.length === 0) return

  for (const file of files) {
    if (!isAllowedImageMime(file.type)) {
      toastWarning(`不支持的图片格式「${file.name}」，仅支持 PNG、JPEG、GIF、WEBP（禁止 SVG）`)
      continue
    }

    uploadingCount.value += 1
    uploadingLabel.value = file.name
    try {
      const result = await uploadImage(file)
      const alt = file.name.replace(/\.[^.]+$/, '') || '图片'
      const imgNode = {
        type: 'image',
        attrs: {
          src: result.url,
          alt,
        },
      }
      if (typeof insertPos === 'number') {
        activeEditor.chain().focus().insertContentAt(insertPos, imgNode).run()
      } else {
        activeEditor.chain().focus().insertContent(imgNode).run()
      }
      toastSuccess('图片上传成功')
    } catch (error: unknown) {
      const msg = error instanceof ApiError ? error.message : '图片上传失败，请稍后重试'
      console.error('可视化编辑器图片上传失败：', error)
      toastError(msg)
    } finally {
      uploadingCount.value = Math.max(0, uploadingCount.value - 1)
    }
  }
}

/** 初始化 Tiptap v3 编辑器实例 */
const editor = useEditor({
  content: props.modelValue ?? '',
  contentType: 'markdown',
  extensions: createZhigeExtensions({
    placeholder: props.placeholder,
    includePlaceholder: true,
    nodeViews: createZhigeNodeViews(),
  }),
  editorProps: {
    attributes: {
      class: 'reader-prose zg-visual-editor',
      spellcheck: 'false',
    },
    handleKeyDown(_view, event) {
      // 拦截 Cmd/Ctrl+S 触发外部保存
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 's') {
        event.preventDefault()
        emit('save')
        return true
      }
      if (slashOpen.value && slashMenuRef.value?.handleKeyDown(event)) {
        return true
      }
      return false
    },
    handlePaste(_view, event) {
      const items = Array.from(event.clipboardData?.items ?? [])
      const imageFiles = items
        .filter((item) => item.kind === 'file' && item.type.startsWith('image/'))
        .map((item) => item.getAsFile())
        .filter((file): file is File => file !== null)
      if (imageFiles.length === 0) return false
      event.preventDefault()
      void handleUploadImageFiles(imageFiles)
      return true
    },
    handleDrop(view, event, _slice, moved) {
      if (moved) return false
      const files = Array.from(event.dataTransfer?.files ?? []).filter((f) =>
        f.type.startsWith('image/'),
      )
      if (files.length === 0) return false
      event.preventDefault()
      const coords = view.posAtCoords({ left: event.clientX, top: event.clientY })
      void handleUploadImageFiles(files, coords?.pos)
      return true
    },
  },
  onCreate({ editor: current }) {
    const latest = props.modelValue ?? ''
    if (latest !== initialMarkdown) {
      isApplyingExternalContent = true
      try {
        lastEmittedMarkdown = latest
        current.commands.setContent(latest, {
          contentType: 'markdown',
          emitUpdate: false,
        })
      } finally {
        isApplyingExternalContent = false
      }
    }
  },
  onUpdate({ editor: current, transaction }) {
    if (isApplyingExternalContent || !transaction.docChanged) return
    const markdown = current.getMarkdown()
    if (markdown === lastEmittedMarkdown) return
    lastEmittedMarkdown = markdown
    emit('update:modelValue', markdown)
    updateSlashMenuState(current)
  },
  onSelectionUpdate({ editor: current }) {
    updateSlashMenuState(current)
  },
  onBlur() {
    window.setTimeout(() => {
      closeSlashMenu()
    }, 120)
  },
})

/** 当前光标是否位于表格内部（用于显示表格行列微条） */
const isInTable = computed<boolean>(() => Boolean(editor.value?.isActive('table')))
/** 是否可执行撤销 */
const canUndo = computed<boolean>(() => Boolean(editor.value?.can().undo()))
/** 是否可执行重做 */
const canRedo = computed<boolean>(() => Boolean(editor.value?.can().redo()))

/**
 * 打开本地图片文件选择对话框。
 */
function triggerImagePicker(): void {
  fileInputRef.value?.click()
}

/**
 * 处理文件选择框变更事件并触发上传。
 *
 * @param event 原生 change 事件
 */
function onFileInputChange(event: Event): void {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  input.value = ''
  if (files.length > 0) {
    void handleUploadImageFiles(files)
  }
}

/**
 * 插入指定背景色、无标题且无图标的纯背景信息框（序列化为 `::: <color>`）。
 *
 * @param colorName 色板名称（如 `purple`、`blue`）
 */
function insertPlainCallout(colorName: string): void {
  activeInsertMenu.value = null
  const current = editor.value
  if (!current) return
  current
    .chain()
    .focus()
    .insertContent({
      type: 'zhigeCallout',
      attrs: {
        variant: 'custom',
        color: colorName,
        icon: null,
        title: '',
        noTitle: true,
      },
      content: [{ type: 'paragraph' }],
    })
    .run()
}

/**
 * 处理顶部工具栏分组插入面板选项点击，关闭浮层并在当前光标处插入对应内容块。
 *
 * @param key 插入项键名
 */
function handleInsertMenuSelect(key: string | number): void {
  activeInsertMenu.value = null
  const current = editor.value
  if (!current) return

  switch (String(key)) {
    case 'callout-tip':
      current.chain().focus().insertContent({
        type: 'zhigeCallout',
        attrs: { variant: 'tip', color: null, icon: null, title: '提示', noTitle: false },
        content: [{ type: 'paragraph' }],
      }).run()
      break
    case 'callout-info':
      current.chain().focus().insertContent({
        type: 'zhigeCallout',
        attrs: { variant: 'info', color: null, icon: null, title: '说明', noTitle: false },
        content: [{ type: 'paragraph' }],
      }).run()
      break
    case 'callout-note':
      current.chain().focus().insertContent({
        type: 'zhigeCallout',
        attrs: { variant: 'note', color: null, icon: null, title: '笔记', noTitle: false },
        content: [{ type: 'paragraph' }],
      }).run()
      break
    case 'callout-warning':
      current.chain().focus().insertContent({
        type: 'zhigeCallout',
        attrs: { variant: 'warning', color: null, icon: null, title: '注意', noTitle: false },
        content: [{ type: 'paragraph' }],
      }).run()
      break
    case 'callout-danger':
      current.chain().focus().insertContent({
        type: 'zhigeCallout',
        attrs: { variant: 'danger', color: null, icon: null, title: '警告', noTitle: false },
        content: [{ type: 'paragraph' }],
      }).run()
      break
    case 'callout-custom':
      current.chain().focus().insertContent({
        type: 'zhigeCallout',
        attrs: { variant: 'custom', color: 'cyan', icon: 'flag', title: '重点说明', noTitle: false },
        content: [{ type: 'paragraph' }],
      }).run()
      break
    case 'code-block':
      current.chain().focus().setCodeBlock({ language: 'ts' }).run()
      break
    case 'code-group':
      current.chain().focus().insertContent({
        type: 'zhigeRawBlock',
        attrs: { blockType: 'code-group', rawMarkdown: DEFAULT_CODE_GROUP_MARKDOWN },
      }).run()
      break
    case 'mermaid':
      current.chain().focus().insertContent({
        type: 'zhigeMermaid',
        attrs: { code: MERMAID_TEMPLATES[0]!.code },
      }).run()
      break
    case 'math-block':
      current.chain().focus().insertContent({
        type: 'zhigeMathBlock',
        attrs: { latex: 'E = mc^2' },
      }).run()
      break
    case 'details':
      current.chain().focus().insertContent({
        type: 'zhigeDetails',
        attrs: { title: '点击展开详情' },
        content: [{ type: 'paragraph' }],
      }).run()
      break
    case 'theorem':
      current.chain().focus().insertContent({
        type: 'zhigeTheorem',
        attrs: { title: '定理' },
        content: [{ type: 'paragraph' }],
      }).run()
      break
    case 'align-center':
      current.chain().focus().insertContent({
        type: 'zhigeAlign',
        attrs: { align: 'center' },
        content: [{ type: 'paragraph' }],
      }).run()
      break
    case 'table':
      current.chain().focus().insertTable({ rows: 3, cols: 3, withHeaderRow: true }).run()
      break
    case 'card-list':
      current.chain().focus().insertContent({
        type: 'zhigeRawBlock',
        attrs: { blockType: 'cardList', rawMarkdown: DEFAULT_CARD_LIST_MARKDOWN },
      }).run()
      break
    case 'card-img-list':
      current.chain().focus().insertContent({
        type: 'zhigeRawBlock',
        attrs: { blockType: 'cardImgList', rawMarkdown: DEFAULT_CARD_IMG_LIST_MARKDOWN },
      }).run()
      break
    case 'upload-image':
      triggerImagePicker()
      break
    default:
      break
  }
}

/**
 * 监听外部 `modelValue` 变化：仅当与 `lastEmittedMarkdown` 不一致时（如切文档、回滚历史、从源码模式切回）
 * 才调用 `setContent`，避免每次击键回流破坏光标与撤销栈。
 */
watch(
  () => props.modelValue,
  (nextValue) => {
    const activeEditor = editor.value
    const normalized = nextValue ?? ''
    if (!activeEditor || normalized === lastEmittedMarkdown) return
    lastEmittedMarkdown = normalized
    isApplyingExternalContent = true
    try {
      activeEditor.commands.setContent(normalized, {
        contentType: 'markdown',
        emitUpdate: false,
      })
    } finally {
      isApplyingExternalContent = false
    }
  },
)

/**
 * 聚焦编辑器正文（若编辑器尚未完成挂载则安全跳过）。
 */
function focus(): void {
  editor.value?.commands.focus()
}

onBeforeUnmount(() => {
  closeSlashMenu()
})

defineExpose({
  focus,
})
</script>

<template>
  <div class="zg-ve-shell">
    <!-- 顶部简洁轻量工具栏（按功能语义分组，避免单下拉过长拥挤） -->
    <header class="zg-ve-toolbar">
      <div class="zg-ve-toolbar-left">
        <!-- 分组 1：提示框 -->
        <NPopover
          trigger="click"
          placement="bottom-start"
          :show-arrow="false"
          raw
          :show="activeInsertMenu === 'callout'"
          @update:show="(val) => handleInsertPopoverShow('callout', val)"
        >
          <template #trigger>
            <button
              type="button"
              class="zg-ve-tool-btn"
              :class="{ 'is-open': activeInsertMenu === 'callout' }"
              aria-label="插入提示框"
              :aria-expanded="activeInsertMenu === 'callout'"
            >
              <Lightbulb :size="14" />
              <span>提示框</span>
              <ChevronDown
                :size="13"
                class="zg-ve-tool-chevron"
                :class="{ 'is-open': activeInsertMenu === 'callout' }"
              />
            </button>
          </template>
          <div class="zg-ve-insert-popover" role="menu" aria-label="选择提示框类型">
            <div class="zg-ve-insert-head">
              <span class="zg-ve-insert-head-title">带标题提示框</span>
              <span class="zg-ve-insert-head-hint">6 种语义配色</span>
            </div>
            <div class="zg-ve-insert-grid">
              <button
                v-for="item in CALLOUT_INSERT_ITEMS"
                :key="item.key"
                type="button"
                class="zg-ve-insert-card"
                role="menuitem"
                :style="{ '--zg-insert-tone': item.tone }"
                @click="handleInsertMenuSelect(item.key)"
              >
                <span class="zg-ve-insert-card-icon">
                  <component :is="item.icon" :size="15" />
                </span>
                <span class="zg-ve-insert-card-meta">
                  <span class="zg-ve-insert-card-title">{{ item.label }}</span>
                  <span class="zg-ve-insert-card-desc">{{ item.desc }}</span>
                </span>
              </button>
            </div>

            <div class="zg-ve-insert-plain-section">
              <div class="zg-ve-insert-plain-head">
                <span class="zg-ve-insert-head-title">纯背景框</span>
                <span class="zg-ve-insert-head-hint">无标题 · 无图标</span>
              </div>
              <div class="zg-ve-insert-plain-grid">
                <button
                  v-for="preset in PLAIN_CALLOUT_COLORS"
                  :key="preset.color"
                  type="button"
                  class="zg-ve-insert-plain-chip"
                  role="menuitem"
                  :style="{ '--zg-insert-tone': `var(--zg-palette-${preset.color})` }"
                  :title="`插入${preset.label}纯背景框（无标题无图标）`"
                  @click="insertPlainCallout(preset.color)"
                >
                  <span class="zg-ve-insert-plain-dot" aria-hidden="true" />
                  <span>{{ preset.label }}</span>
                </button>
              </div>
            </div>
          </div>
        </NPopover>

        <!-- 分组 2：代码与图表 -->
        <NPopover
          trigger="click"
          placement="bottom-start"
          :show-arrow="false"
          raw
          :show="activeInsertMenu === 'code'"
          @update:show="(val) => handleInsertPopoverShow('code', val)"
        >
          <template #trigger>
            <button
              type="button"
              class="zg-ve-tool-btn"
              :class="{ 'is-open': activeInsertMenu === 'code' }"
              aria-label="插入代码与图表"
              :aria-expanded="activeInsertMenu === 'code'"
            >
              <Code2 :size="14" />
              <span>代码与图表</span>
              <ChevronDown
                :size="13"
                class="zg-ve-tool-chevron"
                :class="{ 'is-open': activeInsertMenu === 'code' }"
              />
            </button>
          </template>
          <div class="zg-ve-insert-popover is-wide" role="menu" aria-label="选择代码与图表块">
            <div class="zg-ve-insert-head">
              <span class="zg-ve-insert-head-title">代码、图表与公式</span>
              <span class="zg-ve-insert-head-hint">技术表达</span>
            </div>
            <div class="zg-ve-insert-grid">
              <button
                v-for="item in CODE_INSERT_ITEMS"
                :key="item.key"
                type="button"
                class="zg-ve-insert-card"
                role="menuitem"
                :style="{ '--zg-insert-tone': item.tone }"
                @click="handleInsertMenuSelect(item.key)"
              >
                <span class="zg-ve-insert-card-icon">
                  <component :is="item.icon" :size="15" />
                </span>
                <span class="zg-ve-insert-card-meta">
                  <span class="zg-ve-insert-card-title">{{ item.label }}</span>
                  <span class="zg-ve-insert-card-desc">{{ item.desc }}</span>
                </span>
              </button>
            </div>
          </div>
        </NPopover>

        <!-- 分组 3：排版组件 -->
        <NPopover
          trigger="click"
          placement="bottom-start"
          :show-arrow="false"
          raw
          :show="activeInsertMenu === 'layout'"
          @update:show="(val) => handleInsertPopoverShow('layout', val)"
        >
          <template #trigger>
            <button
              type="button"
              class="zg-ve-tool-btn"
              :class="{ 'is-open': activeInsertMenu === 'layout' }"
              aria-label="插入排版组件"
              :aria-expanded="activeInsertMenu === 'layout'"
            >
              <LayoutGrid :size="14" />
              <span>排版组件</span>
              <ChevronDown
                :size="13"
                class="zg-ve-tool-chevron"
                :class="{ 'is-open': activeInsertMenu === 'layout' }"
              />
            </button>
          </template>
          <div class="zg-ve-insert-popover is-wide" role="menu" aria-label="选择排版与结构组件">
            <div class="zg-ve-insert-head">
              <span class="zg-ve-insert-head-title">排版结构与卡片</span>
              <span class="zg-ve-insert-head-hint">布局组件</span>
            </div>
            <div class="zg-ve-insert-grid">
              <button
                v-for="item in LAYOUT_INSERT_ITEMS"
                :key="item.key"
                type="button"
                class="zg-ve-insert-card"
                role="menuitem"
                :style="{ '--zg-insert-tone': item.tone }"
                @click="handleInsertMenuSelect(item.key)"
              >
                <span class="zg-ve-insert-card-icon">
                  <component :is="item.icon" :size="15" />
                </span>
                <span class="zg-ve-insert-card-meta">
                  <span class="zg-ve-insert-card-title">{{ item.label }}</span>
                  <span class="zg-ve-insert-card-desc">{{ item.desc }}</span>
                </span>
              </button>
            </div>
          </div>
        </NPopover>

        <button
          type="button"
          class="zg-ve-tool-btn"
          title="上传图片（支持粘贴或拖拽）"
          aria-label="上传图片"
          @click="triggerImagePicker"
        >
          <ImagePlus :size="14" />
          <span>图片</span>
        </button>

        <span class="zg-ve-toolbar-sep" />

        <button
          type="button"
          class="zg-ve-tool-icon"
          :disabled="!canUndo"
          title="撤销（Ctrl/Cmd + Z）"
          aria-label="撤销"
          @click="editor?.chain().focus().undo().run()"
        >
          <Undo2 :size="14" />
        </button>
        <button
          type="button"
          class="zg-ve-tool-icon"
          :disabled="!canRedo"
          title="重做（Ctrl/Cmd + Shift + Z）"
          aria-label="重做"
          @click="editor?.chain().focus().redo().run()"
        >
          <Redo2 :size="14" />
        </button>
      </div>

      <div class="zg-ve-toolbar-right">
        <span v-if="uploadingCount > 0" class="zg-ve-upload-status">
          <Loader2 :size="13" class="zg-ve-spin" />
          <span>正在上传 {{ uploadingLabel }}…</span>
        </span>
        <span v-else class="zg-ve-slash-tip">
          输入 <kbd>/</kbd> 插入块 · <kbd>Ctrl+S</kbd> 保存
        </span>
      </div>
    </header>

    <!-- 表格上下文微工具条（仅光标位于表格内时出现） -->
    <div v-if="isInTable && editor" class="zg-ve-table-bar">
      <span class="zg-ve-table-bar-label">表格操作</span>
      <button
        type="button"
        class="zg-ve-table-btn"
        @click="editor.chain().focus().addRowBefore().run()"
      >
        <Rows2 :size="12" />
        <span>上方插行</span>
      </button>
      <button
        type="button"
        class="zg-ve-table-btn"
        @click="editor.chain().focus().addRowAfter().run()"
      >
        <Rows2 :size="12" />
        <span>下方插行</span>
      </button>
      <button
        type="button"
        class="zg-ve-table-btn"
        @click="editor.chain().focus().deleteRow().run()"
      >
        <span>删行</span>
      </button>
      <span class="zg-ve-toolbar-sep" />
      <button
        type="button"
        class="zg-ve-table-btn"
        @click="editor.chain().focus().addColumnBefore().run()"
      >
        <Columns2 :size="12" />
        <span>左侧插列</span>
      </button>
      <button
        type="button"
        class="zg-ve-table-btn"
        @click="editor.chain().focus().addColumnAfter().run()"
      >
        <Columns2 :size="12" />
        <span>右侧插列</span>
      </button>
      <button
        type="button"
        class="zg-ve-table-btn"
        @click="editor.chain().focus().deleteColumn().run()"
      >
        <span>删列</span>
      </button>
      <span class="zg-ve-toolbar-sep" />
      <button
        type="button"
        class="zg-ve-table-btn is-danger"
        @click="editor.chain().focus().deleteTable().run()"
      >
        <Trash2 :size="12" />
        <span>删除表格</span>
      </button>
    </div>

    <!-- 隐藏图片选择框 -->
    <input
      ref="fileInputRef"
      type="file"
      accept="image/png,image/jpeg,image/gif,image/webp"
      multiple
      hidden
      @change="onFileInputChange"
    />

    <!-- 居中单栏可视化编辑画布 -->
    <div class="zg-ve-canvas-scroll">
      <div class="zg-ve-canvas-inner">
        <EditorContent :editor="editor" />
      </div>
    </div>

    <!-- 选中文本悬浮工具条 -->
    <EditorBubbleMenu v-if="editor" :editor="editor" />

    <!-- `/` 斜杠命令浮层菜单 -->
    <SlashCommandMenu
      ref="slashMenuRef"
      :editor="editor ?? null"
      :open="slashOpen"
      :query="slashQuery"
      :range="slashRange"
      :coords="slashCoords"
      @close="closeSlashMenu"
      @upload-image="triggerImagePicker"
    />
  </div>
</template>
