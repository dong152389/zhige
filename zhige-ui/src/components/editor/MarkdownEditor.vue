<script setup lang="ts">
/**
 * 基于 CodeMirror 6 的 Markdown 原地写作编辑器组件。
 * 提供快捷工具栏、`/` 斜杠命令面板、图片粘贴与拖拽上传占位替换、代码高亮主题及分栏滚动行号同步。
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { NDropdown, type DropdownOption } from 'naive-ui'
import {
  Bold,
  Braces,
  ChevronDown,
  Code,
  FileCode2,
  GitBranch,
  Heading2,
  Heading3,
  ImagePlus,
  Italic,
  ListChecks,
  MessageSquareWarning,
  Minus,
  Quote,
  Sigma,
  Table2,
  Upload,
} from 'lucide-vue-next'
import { EditorSelection, Prec } from '@codemirror/state'
import {
  EditorView,
  drawSelection,
  dropCursor,
  highlightActiveLine,
  highlightActiveLineGutter,
  highlightSpecialChars,
  keymap,
  lineNumbers,
  placeholder as cmPlaceholder,
} from '@codemirror/view'
import { defaultKeymap, history, historyKeymap, indentWithTab } from '@codemirror/commands'
import {
  HighlightStyle,
  bracketMatching,
  foldGutter,
  foldKeymap,
  indentOnInput,
  syntaxHighlighting,
} from '@codemirror/language'
import { markdown, markdownLanguage } from '@codemirror/lang-markdown'
import { languages } from '@codemirror/language-data'
import { tags } from '@lezer/highlight'
import { uploadImage } from '@/api/file'
import { ApiError } from '@/api/http'
import { toastError, toastSuccess, toastWarning } from '@/utils/feedback'

/** `/` 斜杠快捷插入命令定义。 */
interface SlashCommand {
  id: string
  label: string
  desc: string
  keywords: string[]
  snippet: string
  cursorOffset?: number
  action?: 'upload-image'
}

const ALLOWED_IMAGE_TYPES = new Set([
  'image/png',
  'image/jpeg',
  'image/gif',
  'image/webp',
])

const SLASH_COMMANDS: SlashCommand[] = [
  {
    id: 'h2',
    label: '二级标题',
    desc: '插入 ## 章节标题',
    keywords: ['h2', 'heading', 'title', 'biaoti', '标题'],
    snippet: '## 章节标题',
  },
  {
    id: 'h3',
    label: '三级标题',
    desc: '插入 ### 小节标题',
    keywords: ['h3', 'heading', 'sub', 'xiaojie', '标题'],
    snippet: '### 小节标题',
  },
  {
    id: 'tip',
    label: '提示信息框 (TIP)',
    desc: '插入 ::: tip 最佳实践信息框',
    keywords: ['tip', 'callout', 'hint', '提示'],
    snippet: '::: tip 提示\n在这里输入提示内容…\n:::\n',
    cursorOffset: 11,
  },
  {
    id: 'info',
    label: '说明信息框 (INFO)',
    desc: '插入 ::: info 背景说明信息框',
    keywords: ['info', 'callout', 'note', '说明'],
    snippet: '::: info 说明\n在这里输入背景说明…\n:::\n',
    cursorOffset: 12,
  },
  {
    id: 'warning',
    label: '注意信息框 (WARNING)',
    desc: '插入 ::: warning 警示信息框',
    keywords: ['warning', 'warn', 'callout', '注意'],
    snippet: '::: warning 注意\n在这里输入注意事项…\n:::\n',
    cursorOffset: 15,
  },
  {
    id: 'danger',
    label: '危险信息框 (DANGER)',
    desc: '插入 ::: danger 严重警告信息框',
    keywords: ['danger', 'error', 'callout', '危险', '警告'],
    snippet: '::: danger 警告\n在这里输入安全警示…\n:::\n',
    cursorOffset: 14,
  },
  {
    id: 'plain',
    label: '纯背景信息框（无标题无图标）',
    desc: '插入 ::: purple 纯色背景容器（可换任意色板名）',
    keywords: ['plain', 'notitle', 'purple', 'blue', 'bg', 'callout', '纯背景', '无标题', '色块'],
    snippet: '::: purple\n在这里输入内容…\n:::\n',
    cursorOffset: 11,
  },
  {
    id: 'details',
    label: '折叠详情 (DETAILS)',
    desc: '插入可展开/折叠区块',
    keywords: ['details', 'collapse', 'fold', '折叠'],
    snippet: '::: details 点击展开详情\n在这里输入折叠内容…\n:::\n',
    cursorOffset: 19,
  },
  {
    id: 'theorem',
    label: '定理容器 (THEOREM)',
    desc: '插入 ::: theorem 定理 / 命题容器',
    keywords: ['theorem', 'axiom', '定理', '命题'],
    snippet: '::: theorem 定理标题\n在这里输入定理内容…\n:::\n',
    cursorOffset: 16,
  },
  {
    id: 'cardList',
    label: '卡片列表 (CARDLIST)',
    desc: '插入 ::: cardList 普通卡片列表',
    keywords: ['cardList', 'card', '卡片', '友链'],
    snippet: '::: cardList\n```yaml\n- name: 卡片名称\n  desc: 一句话简介\n  avatar: https://example.com/avatar.png # 可选\n  link: https://example.com/ # 可选\n  bgColor: \'#CBEAFA\' # 可选\n  textColor: \'#6854A1\' # 可选\n```\n:::\n',
    cursorOffset: 29,
  },
  {
    id: 'cardImgList',
    label: '图文卡片列表 (CARDIMGLIST)',
    desc: '插入 ::: cardImgList 图文卡片列表',
    keywords: ['cardImgList', 'card', 'img', '图文', '卡片', '友链'],
    snippet: '::: cardImgList\n```yaml\n- name: 卡片标题\n  img: https://example.com/cover.jpg\n  desc: 一句话描述 # 可选\n  link: https://example.com/ # 可选\n  author: 作者 # 可选\n  avatar: https://example.com/avatar.png # 可选\n```\n:::\n',
    cursorOffset: 32,
  },
  {
    id: 'center',
    label: '居中布局 (CENTER)',
    desc: '插入 ::: center 居中容器',
    keywords: ['center', 'align', 'layout', '布局', '居中'],
    snippet: '::: center\n在这里输入居中内容…\n:::\n',
    cursorOffset: 10,
  },
  {
    id: 'right',
    label: '右对齐布局 (RIGHT)',
    desc: '插入 ::: right 右对齐容器',
    keywords: ['right', 'align', 'layout', '布局', '右对齐'],
    snippet: '::: right\n在这里输入右对齐内容…\n:::\n',
    cursorOffset: 10,
  },
  {
    id: 'left',
    label: '左对齐布局 (LEFT)',
    desc: '插入 ::: left 左对齐容器',
    keywords: ['left', 'align', 'layout', '布局', '左对齐'],
    snippet: '::: left\n在这里输入左对齐内容…\n:::\n',
    cursorOffset: 9,
  },
  {
    id: 'justify',
    label: '两端对齐布局 (JUSTIFY)',
    desc: '插入 ::: justify 两端对齐容器',
    keywords: ['justify', 'align', 'layout', '布局', '两端对齐'],
    snippet: '::: justify\n在这里输入两端对齐内容…\n:::\n',
    cursorOffset: 12,
  },
  {
    id: 'code-group',
    label: '多标签代码组',
    desc: '插入 ::: code-group Tab 切换代码卡',
    keywords: ['code-group', 'group', 'tab', '代码组'],
    snippet:
      '::: code-group\n```ts [index.ts]\nconsole.log("hello")\n```\n\n```java [App.java]\nSystem.out.println("hello");\n```\n:::\n',
  },
  {
    id: 'code',
    label: '代码块',
    desc: '支持 Shiki 高亮与行高亮 {1,3-5}',
    keywords: ['code', 'fence', 'shiki', '代码'],
    snippet: '```ts\n\n```\n',
    cursorOffset: 6,
  },
  {
    id: 'table',
    label: '表格',
    desc: '插入三列 GFM 表格',
    keywords: ['table', 'grid', '表格'],
    snippet:
      '| 字段 | 类型 | 说明 |\n| :--- | :--- | :--- |\n| id | string | 主键标识 |\n| name | string | 名称 |\n',
  },
  {
    id: 'mermaid-flow',
    label: 'Mermaid 流程图',
    desc: '插入 flowchart LR 图表',
    keywords: ['mermaid', 'flowchart', 'diagram', '流程'],
    snippet: '```mermaid\nflowchart LR\n  A[草稿编辑] --> B[点击发布]\n  B --> C[生成快照]\n```\n',
  },
  {
    id: 'mermaid-seq',
    label: 'Mermaid 时序图',
    desc: '插入 sequenceDiagram 图表',
    keywords: ['mermaid', 'sequence', 'diagram', '时序'],
    snippet: '```mermaid\nsequenceDiagram\n  浏览器->>服务端: 请求数据\n  服务端-->>浏览器: 返回 JSON\n```\n',
  },
  {
    id: 'math',
    label: 'KaTeX 数学公式',
    desc: '插入块级 $$ 公式',
    keywords: ['math', 'katex', 'latex', 'formula', '公式'],
    snippet: '$$\nE = mc^2\n$$\n',
  },
  {
    id: 'task',
    label: '任务清单',
    desc: '插入 GFM 待办勾选列表',
    keywords: ['task', 'todo', 'check', '任务', '待办'],
    snippet: '- [x] 已完成事项\n- [ ] 待完成事项\n',
  },
  {
    id: 'hr',
    label: '分割线',
    desc: '插入水平分隔线',
    keywords: ['hr', 'divider', 'line', '分割线'],
    snippet: '\n---\n\n',
  },
  {
    id: 'image',
    label: '上传图片',
    desc: '支持 PNG / JPEG / GIF / WEBP',
    keywords: ['image', 'img', 'upload', 'pic', '图片'],
    snippet: '',
    action: 'upload-image',
  },
]

const props = withDefaults(
  defineProps<{
    modelValue: string
    readonly?: boolean
  }>(),
  {
    readonly: false,
  },
)

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void
  (e: 'save'): void
  (e: 'scroll-line', line: number): void
}>()

const editorHostRef = ref<HTMLElement | null>(null)
const fileInputRef = ref<HTMLInputElement | null>(null)
const dragOverFiles = ref(false)
const uploadingCount = ref(0)

// `/` 斜杠命令菜单状态
const slashOpen = ref(false)
const slashQuery = ref('')
const slashFrom = ref(0)
const slashActiveIndex = ref(0)
const slashCoords = ref({ top: 0, left: 0 })

const filteredSlashCommands = computed(() => {
  const q = slashQuery.value.trim().toLowerCase()
  if (!q) return SLASH_COMMANDS
  return SLASH_COMMANDS.filter(
    (cmd) =>
      cmd.label.toLowerCase().includes(q) ||
      cmd.desc.toLowerCase().includes(q) ||
      cmd.keywords.some((kw) => kw.toLowerCase().includes(q)),
  )
})

const calloutOptions: DropdownOption[] = [
  { label: '提示 · ::: tip', key: 'tip' },
  { label: '说明 · ::: info', key: 'info' },
  { label: '注意 · ::: warning', key: 'warning' },
  { label: '警告 · ::: danger', key: 'danger' },
  { label: '纯背景框（无标题）· ::: purple', key: 'plain' },
  { label: '折叠 · ::: details', key: 'details' },
  { label: '定理 · ::: theorem', key: 'theorem' },
  { type: 'divider', key: 'layout-divider' },
  { label: '居中 · ::: center', key: 'center' },
  { label: '右对齐 · ::: right', key: 'right' },
  { label: '左对齐 · ::: left', key: 'left' },
  { label: '两端对齐 · ::: justify', key: 'justify' },
  { type: 'divider', key: 'card-divider' },
  { label: '卡片列表 · ::: cardList', key: 'cardList' },
  { label: '图文卡片 · ::: cardImgList', key: 'cardImgList' },
]

const zhigeHighlightStyle = HighlightStyle.define([
  { tag: tags.heading, color: 'var(--zg-text-primary)', fontWeight: '700' },
  { tag: tags.heading1, color: 'var(--zg-text-primary)', fontWeight: '700', fontSize: '1.2em' },
  { tag: tags.heading2, color: 'var(--zg-text-primary)', fontWeight: '700', fontSize: '1.12em' },
  { tag: tags.heading3, color: 'var(--zg-text-primary)', fontWeight: '650', fontSize: '1.05em' },
  { tag: tags.strong, fontWeight: '700', color: 'var(--zg-text-primary)' },
  { tag: tags.emphasis, fontStyle: 'italic' },
  { tag: tags.strikethrough, textDecoration: 'line-through', color: 'var(--zg-text-muted)' },
  { tag: [tags.link, tags.url], color: 'var(--zg-accent-text)', textDecoration: 'underline' },
  { tag: tags.monospace, color: 'var(--zg-inline-code-text)', fontFamily: 'var(--zg-font-mono)' },
  { tag: tags.quote, color: 'var(--zg-text-muted)', fontStyle: 'italic' },
  { tag: tags.keyword, color: 'var(--zg-syn-kw)' },
  { tag: tags.string, color: 'var(--zg-syn-str)' },
  { tag: tags.number, color: 'var(--zg-syn-num)' },
  { tag: tags.comment, color: 'var(--zg-syn-cmt)', fontStyle: 'italic' },
  { tag: [tags.function(tags.variableName), tags.labelName], color: 'var(--zg-syn-fn)' },
  { tag: [tags.typeName, tags.className], color: 'var(--zg-syn-type)' },
  { tag: tags.processingInstruction, color: 'var(--zg-accent)' },
  { tag: tags.meta, color: 'var(--zg-text-faint)' },
])

const zhigeEditorTheme = EditorView.theme({
  '&': {
    height: '100%',
    backgroundColor: 'var(--zg-bg-canvas)',
    color: 'var(--zg-text-primary)',
    fontSize: '14px',
  },
  '&.cm-focused': {
    outline: 'none',
  },
  '.cm-scroller': {
    fontFamily: 'var(--zg-font-mono)',
    lineHeight: '1.78',
    overflow: 'auto',
    padding: '18px 0 64px',
  },
  '.cm-content': {
    padding: '0 24px 0 12px',
    caretColor: 'var(--zg-accent)',
    maxWidth: '860px',
  },
  '.cm-line': {
    padding: '0 2px',
  },
  '.cm-gutters': {
    backgroundColor: 'var(--zg-bg-canvas)',
    color: 'var(--zg-text-faint)',
    borderRight: '1px solid var(--zg-border-subtle)',
    paddingLeft: '8px',
    paddingRight: '4px',
    userSelect: 'none',
  },
  '.cm-lineNumbers .cm-gutterElement': {
    minWidth: '30px',
    fontSize: '12px',
    opacity: '0.65',
  },
  '.cm-activeLine': {
    backgroundColor: 'var(--zg-bg-hover)',
  },
  '.cm-activeLineGutter': {
    backgroundColor: 'transparent',
    color: 'var(--zg-accent-text)',
    fontWeight: '600',
  },
  '.cm-selectionBackground, &.cm-focused .cm-selectionBackground, ::selection': {
    backgroundColor: 'var(--zg-accent-soft-hover)',
  },
  '.cm-cursor, .cm-dropCursor': {
    borderLeftColor: 'var(--zg-accent)',
    borderLeftWidth: '2px',
  },
  '.cm-foldGutter .cm-gutterElement': {
    padding: '0 2px',
    color: 'var(--zg-text-faint)',
  },
  '.cm-placeholder': {
    color: 'var(--zg-text-faint)',
    fontFamily: 'var(--zg-font-sans)',
  },
})

let editorView: EditorView | null = null
let lastEmittedValue = props.modelValue
let scrollRaf: number | null = null
let uploadSeq = 0

/** 关闭 `/` 斜杠命令面板并重置筛选与选中状态。 */
function closeSlashMenu(): void {
  slashOpen.value = false
  slashQuery.value = ''
  slashActiveIndex.value = 0
}

/**
 * 根据当前光标位置与行首前缀实时更新 `/` 斜杠命令面板状态及弹层坐标。
 *
 * @param view 当前 CodeMirror 编辑器视图实例
 */
function updateSlashMenuState(view: EditorView): void {
  const selection = view.state.selection.main
  if (!selection.empty) {
    closeSlashMenu()
    return
  }

  const cursorPos = selection.head
  const line = view.state.doc.lineAt(cursorPos)
  const beforeCursor = line.text.slice(0, cursorPos - line.from)
  // 仅当 / 位于行首或空白字符后时触发，避免 URL 或路径误触发
  const match = beforeCursor.match(/(?:^|\s)\/([^\s/]{0,20})$/)
  if (!match) {
    closeSlashMenu()
    return
  }

  const query = match[1] ?? ''
  const slashIndexInLine = beforeCursor.lastIndexOf('/')
  slashFrom.value = line.from + slashIndexInLine
  slashQuery.value = query
  slashActiveIndex.value = 0

  const coords = view.coordsAtPos(cursorPos)
  if (coords) {
    const menuWidth = 272
    const menuMaxHeight = 320
    const left = Math.max(12, Math.min(coords.left, window.innerWidth - menuWidth - 16))
    const openAbove = coords.bottom + menuMaxHeight > window.innerHeight && coords.top > menuMaxHeight
    const top = openAbove ? Math.max(12, coords.top - menuMaxHeight) : coords.bottom + 6
    slashCoords.value = { top, left }
  }
  slashOpen.value = true
}

/**
 * 执行选中的斜杠命令，替换触发文本或拉起图片上传选择器。
 *
 * @param cmd 用户选中的斜杠命令配置
 */
function applySlashCommand(cmd: SlashCommand): void {
  const view = editorView
  if (!view) return

  const from = slashFrom.value
  const to = view.state.selection.main.head
  closeSlashMenu()

  if (cmd.action === 'upload-image') {
    view.dispatch({
      changes: { from, to, insert: '' },
      selection: EditorSelection.cursor(from),
    })
    view.focus()
    triggerImagePicker()
    return
  }

  const snippet = cmd.snippet
  const nextCursor =
    cmd.cursorOffset !== undefined ? from + cmd.cursorOffset : from + snippet.length

  view.dispatch({
    changes: { from, to, insert: snippet },
    selection: EditorSelection.cursor(nextCursor),
    scrollIntoView: true,
  })
  view.focus()
}

/**
 * 使用指定前后缀包裹当前选区文本；若无选区则插入占位文本并选中。
 *
 * @param prefix 起始标记文本（如 `**`）
 * @param suffix 结束标记文本（如 `**`）
 * @param fallbackText 未选中文本时填入的默认占位文案
 */
function wrapSelection(prefix: string, suffix: string, fallbackText: string): void {
  const view = editorView
  if (!view) return
  const { from, to } = view.state.selection.main
  const selected = view.state.sliceDoc(from, to)
  const inner = selected || fallbackText
  const insert = `${prefix}${inner}${suffix}`

  view.dispatch({
    changes: { from, to, insert },
    selection: selected
      ? EditorSelection.range(from + prefix.length, from + prefix.length + selected.length)
      : EditorSelection.range(from + prefix.length, from + prefix.length + fallbackText.length),
    scrollIntoView: true,
  })
  view.focus()
}

/**
 * 在当前光标所在行的行首插入前缀标记（如标题或引用符号）。
 *
 * @param prefix 要插入的行首前缀字符串
 */
function prefixCurrentLine(prefix: string): void {
  const view = editorView
  if (!view) return
  const { head } = view.state.selection.main
  const line = view.state.doc.lineAt(head)
  view.dispatch({
    changes: { from: line.from, to: line.from, insert: prefix },
    selection: EditorSelection.cursor(head + prefix.length),
    scrollIntoView: true,
  })
  view.focus()
}

/**
 * 在光标位置插入块级 Markdown 片段，必要时自动补齐前置空行。
 *
 * @param snippet 要插入的 Markdown 块内容
 * @param cursorOffset 插入后光标相对片段起点的偏移量
 */
function insertBlockSnippet(snippet: string, cursorOffset?: number): void {
  const view = editorView
  if (!view) return
  const { from, to } = view.state.selection.main
  const line = view.state.doc.lineAt(from)
  const needsLeadingNewline = from > line.from && line.text.slice(0, from - line.from).trim() !== ''
  const finalSnippet = needsLeadingNewline ? `\n\n${snippet}` : snippet
  const cursorPos =
    cursorOffset !== undefined
      ? from + (needsLeadingNewline ? 2 : 0) + cursorOffset
      : from + finalSnippet.length

  view.dispatch({
    changes: { from, to, insert: finalSnippet },
    selection: EditorSelection.cursor(cursorPos),
    scrollIntoView: true,
  })
  view.focus()
}

/**
 * 处理工具栏信息框 / 布局容器下拉菜单的选择事件并插入对应容器语法。
 *
 * @param key 容器类型标识（tip / info / warning / danger / details / theorem / center / right / left / justify / cardList / cardImgList）
 */
function handleCalloutSelect(key: string | number): void {
  const map: Record<string, SlashCommand | undefined> = {
    tip: SLASH_COMMANDS.find((c) => c.id === 'tip'),
    info: SLASH_COMMANDS.find((c) => c.id === 'info'),
    warning: SLASH_COMMANDS.find((c) => c.id === 'warning'),
    danger: SLASH_COMMANDS.find((c) => c.id === 'danger'),
    plain: SLASH_COMMANDS.find((c) => c.id === 'plain'),
    details: SLASH_COMMANDS.find((c) => c.id === 'details'),
    theorem: SLASH_COMMANDS.find((c) => c.id === 'theorem'),
    cardList: SLASH_COMMANDS.find((c) => c.id === 'cardList'),
    cardImgList: SLASH_COMMANDS.find((c) => c.id === 'cardImgList'),
    center: SLASH_COMMANDS.find((c) => c.id === 'center'),
    right: SLASH_COMMANDS.find((c) => c.id === 'right'),
    left: SLASH_COMMANDS.find((c) => c.id === 'left'),
    justify: SLASH_COMMANDS.find((c) => c.id === 'justify'),
  }
  const cmd = map[String(key)]
  if (cmd) {
    insertBlockSnippet(cmd.snippet, cmd.cursorOffset)
  }
}

/** 触发隐藏的图片文件选择输入框。 */
function triggerImagePicker(): void {
  fileInputRef.value?.click()
}

/**
 * 清洗文件名生成安全的 Markdown 图片替代文本（移除方括号、圆括号及扩展名）。
 *
 * @param name 原始图片文件名
 * @returns 适合写入 Markdown 的 alt 文本
 */
function sanitizeMarkdownAlt(name: string): string {
  return name.replace(/[[\]()]/g, '').replace(/\.[^.]+$/, '').trim() || '图片'
}

/**
 * 在文档全文中查找指定上传占位符并替换为目标 Markdown 内容或空串。
 *
 * @param placeholder 待替换的临时占位符文本
 * @param replacement 替换后的正式内容
 */
function replacePlaceholderInDoc(placeholder: string, replacement: string): void {
  const view = editorView
  if (!view) return
  const currentDoc = view.state.doc.toString()
  const idx = currentDoc.indexOf(placeholder)
  if (idx === -1) return
  view.dispatch({
    changes: { from: idx, to: idx + placeholder.length, insert: replacement },
  })
}

/**
 * 依次校验并上传图片文件列表，期间在光标处插入上传占位符并在完成后替换。
 *
 * @param files 待上传的图片文件数组
 * @returns 全部图片处理完成后的 Promise
 */
async function handleImageFiles(files: File[]): Promise<void> {
  const view = editorView
  if (!view || files.length === 0) return

  for (const file of files) {
    if (file.type === 'image/svg+xml' || /\.svg$/i.test(file.name)) {
      toastWarning('出于安全考虑，禁止上传 SVG 图片，请使用 PNG、JPEG、GIF 或 WEBP')
      continue
    }
    if (!ALLOWED_IMAGE_TYPES.has(file.type)) {
      toastWarning(`不支持的文件格式：${file.name}（仅支持 PNG / JPEG / GIF / WEBP）`)
      continue
    }

    uploadSeq += 1
    const placeholder = `![上传中...](uploading-${Date.now()}-${uploadSeq})`
    const pos = view.state.selection.main.head
    const line = view.state.doc.lineAt(pos)
    const needNewline = line.text.trim().length > 0 && pos === line.to
    const inserted = needNewline ? `\n${placeholder}\n` : `${placeholder}`

    view.dispatch({
      changes: { from: pos, to: pos, insert: inserted },
      selection: EditorSelection.cursor(pos + inserted.length),
      scrollIntoView: true,
    })

    uploadingCount.value += 1
    try {
      const result = await uploadImage(file)
      const alt = sanitizeMarkdownAlt(result.originalName || file.name)
      replacePlaceholderInDoc(placeholder, `![${alt}](${result.url})`)
      toastSuccess('图片已上传')
    } catch (error: unknown) {
      replacePlaceholderInDoc(placeholder, '')
      toastError(error instanceof ApiError ? error.message : '图片上传失败，请稍后重试')
    } finally {
      uploadingCount.value = Math.max(0, uploadingCount.value - 1)
    }
  }
}

/**
 * 处理文件选择输入框变更事件并触发图片上传流程。
 *
 * @param event 原生 change 事件对象
 */
function handleFileInputChange(event: Event): void {
  const input = event.target as HTMLInputElement | null
  const fileList = input?.files
  if (!fileList || fileList.length === 0) return
  const files = Array.from(fileList)
  if (input) input.value = ''
  void handleImageFiles(files)
}

/**
 * 从剪贴板或拖拽的 DataTransfer 对象中筛选出图片文件（含 SVG 以便给出安全拦截提示）。
 *
 * @param transfer 浏览器原生 DataTransfer 对象
 * @returns 提取到的图片文件列表
 */
function extractImageFiles(transfer: DataTransfer | null): File[] {
  if (!transfer) return []
  const images: File[] = []
  if (transfer.items && transfer.items.length > 0) {
    for (const item of Array.from(transfer.items)) {
      if (item.kind === 'file') {
        const file = item.getAsFile()
        if (file && (file.type.startsWith('image/') || /\.svg$/i.test(file.name))) {
          images.push(file)
        }
      }
    }
  } else if (transfer.files && transfer.files.length > 0) {
    for (const file of Array.from(transfer.files)) {
      if (file.type.startsWith('image/') || /\.svg$/i.test(file.name)) {
        images.push(file)
      }
    }
  }
  return images
}

/** 使用 requestAnimationFrame 节流监听编辑器滚动，并向上通知当前顶部源码行号。 */
function handleScroll(): void {
  const view = editorView
  if (!view || scrollRaf !== null) return
  scrollRaf = window.requestAnimationFrame(() => {
    scrollRaf = null
    if (!editorView) return
    const scrollTop = editorView.scrollDOM.scrollTop
    const block = editorView.lineBlockAtHeight(scrollTop)
    const topLine = editorView.state.doc.lineAt(block.from).number
    emit('scroll-line', topLine)
  })
}

const slashNavigationKeymap = Prec.highest(
  keymap.of([
    {
      key: 'ArrowDown',
      run: () => {
        if (!slashOpen.value || filteredSlashCommands.value.length === 0) return false
        slashActiveIndex.value = (slashActiveIndex.value + 1) % filteredSlashCommands.value.length
        return true
      },
    },
    {
      key: 'ArrowUp',
      run: () => {
        if (!slashOpen.value || filteredSlashCommands.value.length === 0) return false
        slashActiveIndex.value =
          (slashActiveIndex.value - 1 + filteredSlashCommands.value.length) %
          filteredSlashCommands.value.length
        return true
      },
    },
    {
      key: 'Enter',
      run: () => {
        if (!slashOpen.value) return false
        const target = filteredSlashCommands.value[slashActiveIndex.value]
        if (!target) {
          closeSlashMenu()
          return false
        }
        applySlashCommand(target)
        return true
      },
    },
    {
      key: 'Escape',
      run: () => {
        if (!slashOpen.value) return false
        closeSlashMenu()
        return true
      },
    },
  ]),
)

const editorShortcuts = keymap.of([
  {
    key: 'Mod-s',
    run: () => {
      emit('save')
      return true
    },
  },
  {
    key: 'Mod-b',
    run: () => {
      wrapSelection('**', '**', '加粗文本')
      return true
    },
  },
  {
    key: 'Mod-i',
    run: () => {
      wrapSelection('*', '*', '斜体文本')
      return true
    },
  },
])

/** 初始化并挂载 CodeMirror 6 编辑器实例与事件监听。 */
function mountEditor(): void {
  if (!editorHostRef.value) return

  const view = new EditorView({
    doc: props.modelValue,
    parent: editorHostRef.value,
    extensions: [
      slashNavigationKeymap,
      editorShortcuts,
      lineNumbers(),
      highlightActiveLineGutter(),
      highlightSpecialChars(),
      history(),
      foldGutter(),
      drawSelection(),
      dropCursor(),
      indentOnInput(),
      bracketMatching(),
      highlightActiveLine(),
      EditorView.lineWrapping,
      cmPlaceholder('开始写作… 输入 / 唤起快捷块，支持直接粘贴或拖拽图片上传'),
      markdown({ base: markdownLanguage, codeLanguages: languages }),
      syntaxHighlighting(zhigeHighlightStyle, { fallback: true }),
      zhigeEditorTheme,
      keymap.of([indentWithTab, ...defaultKeymap, ...historyKeymap, ...foldKeymap]),
      EditorView.updateListener.of((update) => {
        if (update.docChanged) {
          const next = update.state.doc.toString()
          lastEmittedValue = next
          emit('update:modelValue', next)
        }
        if (update.docChanged || update.selectionSet) {
          updateSlashMenuState(update.view)
        }
      }),
      EditorView.domEventHandlers({
        paste: (event) => {
          const images = extractImageFiles(event.clipboardData)
          if (images.length > 0) {
            event.preventDefault()
            void handleImageFiles(images)
            return true
          }
          return false
        },
        dragover: (event) => {
          if (event.dataTransfer?.types.includes('Files')) {
            event.preventDefault()
            dragOverFiles.value = true
          }
          return false
        },
        dragleave: (event) => {
          const related = event.relatedTarget as Node | null
          if (!related || !editorHostRef.value?.contains(related)) {
            dragOverFiles.value = false
          }
          return false
        },
        drop: (event) => {
          dragOverFiles.value = false
          const images = extractImageFiles(event.dataTransfer)
          if (images.length > 0) {
            event.preventDefault()
            void handleImageFiles(images)
            return true
          }
          return false
        },
        blur: () => {
          window.setTimeout(() => {
            closeSlashMenu()
          }, 120)
          return false
        },
      }),
    ],
  })

  view.scrollDOM.addEventListener('scroll', handleScroll, { passive: true })
  editorView = view
}

watch(
  () => props.modelValue,
  (nextValue) => {
    if (!editorView) return
    if (nextValue === lastEmittedValue) return
    const current = editorView.state.doc.toString()
    if (nextValue === current) {
      lastEmittedValue = nextValue
      return
    }
    lastEmittedValue = nextValue
    editorView.dispatch({
      changes: { from: 0, to: current.length, insert: nextValue },
    })
  },
)

onMounted(() => {
  mountEditor()
})

onBeforeUnmount(() => {
  if (scrollRaf !== null) {
    window.cancelAnimationFrame(scrollRaf)
    scrollRaf = null
  }
  editorView?.scrollDOM.removeEventListener('scroll', handleScroll)
  editorView?.destroy()
  editorView = null
})

/** 聚焦编辑器输入区域。 */
function focus(): void {
  editorView?.focus()
}

/**
 * 在当前编辑器光标处插入指定块级文本片段。
 *
 * @param snippet 待插入的 Markdown 文本片段
 */
function insertText(snippet: string): void {
  insertBlockSnippet(snippet)
}

defineExpose({
  focus,
  insertText,
})
</script>

<template>
  <div class="relative flex h-full min-h-0 flex-col bg-canvas">
    <!-- 极简写作工具栏 -->
    <div class="flex shrink-0 flex-wrap items-center gap-0.5 border-b border-line-subtle bg-subtle/60 px-3 py-1.5">
      <button type="button" class="zg-tb-btn" title="加粗 (Ctrl+B)" @click="wrapSelection('**', '**', '加粗文本')">
        <Bold :size="14.5" />
      </button>
      <button type="button" class="zg-tb-btn" title="斜体 (Ctrl+I)" @click="wrapSelection('*', '*', '斜体文本')">
        <Italic :size="14.5" />
      </button>

      <span class="zg-tb-sep" />

      <button type="button" class="zg-tb-btn" title="二级标题" @click="prefixCurrentLine('## ')">
        <Heading2 :size="15" />
      </button>
      <button type="button" class="zg-tb-btn" title="三级标题" @click="prefixCurrentLine('### ')">
        <Heading3 :size="15" />
      </button>
      <button type="button" class="zg-tb-btn" title="引用" @click="prefixCurrentLine('> ')">
        <Quote :size="14" />
      </button>
      <button type="button" class="zg-tb-btn" title="任务清单" @click="insertBlockSnippet('- [ ] 待办事项\n')">
        <ListChecks :size="14.5" />
      </button>

      <span class="zg-tb-sep" />

      <button type="button" class="zg-tb-btn" title="行内代码" @click="wrapSelection('`', '`', 'code')">
        <Code :size="14.5" />
      </button>
      <button type="button" class="zg-tb-btn" title="代码块" @click="insertBlockSnippet('```ts\n\n```\n', 6)">
        <FileCode2 :size="14.5" />
      </button>
      <button
        type="button"
        class="zg-tb-btn"
        title="多标签代码组 (::: code-group)"
        @click="insertBlockSnippet(SLASH_COMMANDS.find((c) => c.id === 'code-group')!.snippet)"
      >
        <Braces :size="14" />
      </button>

      <NDropdown trigger="click" placement="bottom-start" :options="calloutOptions" @select="handleCalloutSelect">
        <button type="button" class="zg-tb-btn w-auto gap-0.5 px-1.5" title="信息框 / 布局 / 卡片容器">
          <MessageSquareWarning :size="14" />
          <ChevronDown :size="11" />
        </button>
      </NDropdown>

      <span class="zg-tb-sep" />

      <button
        type="button"
        class="zg-tb-btn"
        title="表格"
        @click="insertBlockSnippet(SLASH_COMMANDS.find((c) => c.id === 'table')!.snippet)"
      >
        <Table2 :size="14.5" />
      </button>
      <button
        type="button"
        class="zg-tb-btn"
        title="KaTeX 公式块"
        @click="insertBlockSnippet('$$\nE = mc^2\n$$\n')"
      >
        <Sigma :size="14.5" />
      </button>
      <button
        type="button"
        class="zg-tb-btn"
        title="Mermaid 流程图"
        @click="insertBlockSnippet(SLASH_COMMANDS.find((c) => c.id === 'mermaid-flow')!.snippet)"
      >
        <GitBranch :size="14" />
      </button>
      <button type="button" class="zg-tb-btn" title="分割线" @click="insertBlockSnippet('\n---\n\n')">
        <Minus :size="14.5" />
      </button>

      <span class="zg-tb-sep" />

      <button type="button" class="zg-tb-btn w-auto gap-1 px-2 text-[12px]" title="上传图片" @click="triggerImagePicker">
        <ImagePlus :size="14" />
        <span class="hidden sm:inline">图片</span>
      </button>

      <span v-if="uploadingCount > 0" class="ml-auto inline-flex items-center gap-1 text-[11.5px] text-accent-text">
        <Upload :size="12" class="animate-bounce" />
        上传中 ({{ uploadingCount }})…
      </span>
      <span v-else class="ml-auto hidden font-mono text-[11px] text-ink-faint lg:inline">
        输入 / 插入快捷块
      </span>
    </div>

    <!-- CodeMirror 6 挂载容器 -->
    <div ref="editorHostRef" class="relative min-h-0 flex-1 overflow-hidden" />

    <!-- 隐藏图片选择器 -->
    <input
      ref="fileInputRef"
      type="file"
      accept="image/png,image/jpeg,image/gif,image/webp"
      multiple
      class="hidden"
      @change="handleFileInputChange"
    />

    <!-- 拖拽图片上传提示遮罩 -->
    <div
      v-if="dragOverFiles"
      class="pointer-events-none absolute inset-3 z-30 flex flex-col items-center justify-center rounded-card border-2 border-dashed border-[var(--zg-accent)] bg-[var(--zg-accent-soft)] backdrop-blur-[2px]"
    >
      <ImagePlus :size="28" class="text-accent-text" />
      <p class="mt-2 text-[14px] font-semibold text-accent-text">松开鼠标即可上传图片</p>
      <p class="mt-0.5 text-[12px] text-ink-muted">仅支持 PNG / JPEG / GIF / WEBP（禁止 SVG）</p>
    </div>

    <!-- `/` 斜杠命令面板 -->
    <Teleport to="body">
      <div
        v-if="slashOpen"
        class="fixed z-[1200] w-[272px] max-h-[320px] overflow-y-auto rounded-card border border-line bg-elevated p-1.5 shadow-popover"
        :style="{ top: `${slashCoords.top}px`, left: `${slashCoords.left}px` }"
        role="listbox"
        aria-label="斜杠快捷命令"
      >
        <div class="px-2 pb-1 pt-0.5 text-[10.5px] font-medium uppercase tracking-wider text-ink-faint">
          快捷插入 · {{ slashQuery ? `筛选 "${slashQuery}"` : '方向键选择' }}
        </div>

        <div
          v-if="filteredSlashCommands.length === 0"
          class="px-2.5 py-4 text-center text-[12.5px] text-ink-faint"
        >
          无匹配指令
        </div>

        <button
          v-for="(cmd, idx) in filteredSlashCommands"
          :key="cmd.id"
          type="button"
          class="flex w-full flex-col gap-0.5 rounded-control px-2.5 py-1.5 text-left transition-colors cursor-pointer"
          :class="
            idx === slashActiveIndex
              ? 'bg-accent-soft text-accent-text'
              : 'text-ink-primary hover:bg-[var(--zg-bg-hover)]'
          "
          @mousedown.prevent="applySlashCommand(cmd)"
          @mouseenter="slashActiveIndex = idx"
        >
          <span class="text-[12.5px] font-medium leading-tight">{{ cmd.label }}</span>
          <span class="truncate text-[11px] text-ink-faint">{{ cmd.desc }}</span>
        </button>
      </div>
    </Teleport>
  </div>
</template>

<style scoped>
.zg-tb-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 6px;
  border: 0;
  background: transparent;
  color: var(--zg-text-secondary);
  cursor: pointer;
  transition: background-color 120ms var(--zg-ease), color 120ms var(--zg-ease);
}

.zg-tb-btn:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.zg-tb-sep {
  display: inline-block;
  width: 1px;
  height: 16px;
  margin: 0 4px;
  background-color: var(--zg-border-default);
}
</style>
