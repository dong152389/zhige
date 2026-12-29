<script setup lang="ts">
/**
 * Notion 风格 `/` 斜杠命令浮层菜单。
 * 支持分组展示（基础块、提示信息框、代码与图表、排版与表格、媒体）、
 * 中英文及拼音关键词实时过滤、光标位置自适应定位与 `↑ / ↓ / Enter / Esc` 键盘操作。
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch, type Component, type CSSProperties } from 'vue'
import type { Editor } from '@tiptap/vue-3'
import {
  AlignCenter,
  ChevronRightSquare,
  Code2,
  FileWarning,
  Heading1,
  Heading2,
  Heading3,
  Heading4,
  ImagePlus,
  Info,
  Layers,
  LayoutGrid,
  Lightbulb,
  List,
  ListChecks,
  ListOrdered,
  Minus,
  NotebookPen,
  Pilcrow,
  Quote,
  Sigma,
  Sparkles,
  Square,
  Table2,
  TriangleAlert,
  Workflow,
  BookOpen,
} from 'lucide-vue-next'
import {
  DEFAULT_CARD_IMG_LIST_MARKDOWN,
  DEFAULT_CARD_LIST_MARKDOWN,
  DEFAULT_CODE_GROUP_MARKDOWN,
  MERMAID_TEMPLATES,
} from './constants'

/** 斜杠命令分组名称 */
type SlashGroup = '基础块' | '提示信息框' | '代码与图表' | '排版与表格' | '媒体'

/** 单条斜杠命令定义 */
interface SlashCommandItem {
  /** 命令唯一标识 */
  id: string
  /** 所属分组 */
  group: SlashGroup
  /** 菜单标题 */
  title: string
  /** 简短说明 */
  desc: string
  /** 图标组件 */
  icon: Component
  /** 搜索关键词（中英文与拼音） */
  keywords: string[]
  /** 选中后执行的编辑器插入逻辑（调用前已自动删掉触发词 `/xxx`） */
  action: (editor: Editor, range: { from: number; to: number }) => void
}

const props = defineProps<{
  /** 当前 Tiptap 编辑器实例 */
  editor: Editor | null
  /** 菜单是否打开 */
  open: boolean
  /** 触发 `/` 后的搜索关键词 */
  query: string
  /** 触发词在文档中的起止范围 */
  range: { from: number; to: number } | null
  /** 锚点屏幕坐标 */
  coords: { left: number; top: number; bottom: number } | null
}>()

const emit = defineEmits<{
  /** 关闭菜单 */
  (e: 'close'): void
  /** 请求触发图片上传选择框 */
  (e: 'upload-image'): void
}>()

/** 浮层根元素引用（用于计算视口边界防溢出） */
const menuRef = ref<HTMLElement | null>(null)
/** 当前键盘高亮命令索引（在扁平过滤列表中的下标） */
const activeIndex = ref(0)

/** 斜杠命令分组顺序 */
const GROUP_ORDER: SlashGroup[] = [
  '基础块',
  '提示信息框',
  '代码与图表',
  '排版与表格',
  '媒体',
]

/** 全量斜杠命令配置 */
const ALL_COMMANDS = computed<SlashCommandItem[]>(() => [
  // 基础块
  {
    id: 'paragraph',
    group: '基础块',
    title: '正文段落',
    desc: '普通文本段落',
    icon: Pilcrow,
    keywords: ['p', 'text', 'paragraph', 'zhengwen', 'duanluo', '正文', '段落'],
    action: (editor, range) => {
      editor.chain().focus().deleteRange(range).setParagraph().run()
    },
  },
  {
    id: 'h1',
    group: '基础块',
    title: '一级标题',
    desc: '大号文档主标题',
    icon: Heading1,
    keywords: ['h1', 'heading1', 'title', 'biaoti', '一级', '标题'],
    action: (editor, range) => {
      editor.chain().focus().deleteRange(range).setHeading({ level: 1 }).run()
    },
  },
  {
    id: 'h2',
    group: '基础块',
    title: '二级标题',
    desc: '章节大标题（自动进 TOC）',
    icon: Heading2,
    keywords: ['h2', 'heading2', 'section', 'zhangjie', '二级', '标题'],
    action: (editor, range) => {
      editor.chain().focus().deleteRange(range).setHeading({ level: 2 }).run()
    },
  },
  {
    id: 'h3',
    group: '基础块',
    title: '三级标题',
    desc: '子章节标题（自动进 TOC）',
    icon: Heading3,
    keywords: ['h3', 'heading3', 'sub', '三级', '标题'],
    action: (editor, range) => {
      editor.chain().focus().deleteRange(range).setHeading({ level: 3 }).run()
    },
  },
  {
    id: 'h4',
    group: '基础块',
    title: '四级标题',
    desc: '小节标题（自动进 TOC）',
    icon: Heading4,
    keywords: ['h4', 'heading4', 'xiaojie', '四级', '标题'],
    action: (editor, range) => {
      editor.chain().focus().deleteRange(range).setHeading({ level: 4 }).run()
    },
  },
  {
    id: 'bullet-list',
    group: '基础块',
    title: '无序列表',
    desc: '项目符号清单',
    icon: List,
    keywords: ['ul', 'bullet', 'list', 'liebiao', 'wuxu', '列表', '无序'],
    action: (editor, range) => {
      editor.chain().focus().deleteRange(range).toggleBulletList().run()
    },
  },
  {
    id: 'ordered-list',
    group: '基础块',
    title: '有序列表',
    desc: '编号步骤清单',
    icon: ListOrdered,
    keywords: ['ol', 'ordered', 'number', 'youxu', 'bianhao', '有序', '编号'],
    action: (editor, range) => {
      editor.chain().focus().deleteRange(range).toggleOrderedList().run()
    },
  },
  {
    id: 'task-list',
    group: '基础块',
    title: '任务清单',
    desc: '可勾选的待办列表',
    icon: ListChecks,
    keywords: ['todo', 'task', 'check', 'daiban', 'renwu', '待办', '任务', '勾选'],
    action: (editor, range) => {
      editor.chain().focus().deleteRange(range).toggleTaskList().run()
    },
  },
  {
    id: 'blockquote',
    group: '基础块',
    title: '引用块',
    desc: '摘录或重点引用',
    icon: Quote,
    keywords: ['quote', 'blockquote', 'yinyong', '引用'],
    action: (editor, range) => {
      editor.chain().focus().deleteRange(range).toggleBlockquote().run()
    },
  },
  {
    id: 'hr',
    group: '基础块',
    title: '分隔线',
    desc: '水平视觉分割线',
    icon: Minus,
    keywords: ['hr', 'divider', 'line', 'fengexian', '分隔', '分割线'],
    action: (editor, range) => {
      editor.chain().focus().deleteRange(range).setHorizontalRule().run()
    },
  },

  // 提示信息框
  {
    id: 'callout-tip',
    group: '提示信息框',
    title: '提示框 · 技巧',
    desc: '绿色 ::: tip 提示框',
    icon: Lightbulb,
    keywords: ['callout', 'tip', 'tishi', 'jiqiao', '提示', '技巧', 'green'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeCallout',
          attrs: { variant: 'tip', color: null, icon: null, title: '提示', noTitle: false },
          content: [{ type: 'paragraph' }],
        })
        .run()
    },
  },
  {
    id: 'callout-info',
    group: '提示信息框',
    title: '提示框 · 说明',
    desc: '蓝色 ::: info 信息框',
    icon: Info,
    keywords: ['callout', 'info', 'shuoming', 'xinxi', '说明', '信息', 'blue'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeCallout',
          attrs: { variant: 'info', color: null, icon: null, title: '说明', noTitle: false },
          content: [{ type: 'paragraph' }],
        })
        .run()
    },
  },
  {
    id: 'callout-note',
    group: '提示信息框',
    title: '提示框 · 笔记',
    desc: '紫色 ::: note 笔记框',
    icon: NotebookPen,
    keywords: ['callout', 'note', 'biji', '笔记', 'purple'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeCallout',
          attrs: { variant: 'note', color: null, icon: null, title: '笔记', noTitle: false },
          content: [{ type: 'paragraph' }],
        })
        .run()
    },
  },
  {
    id: 'callout-warning',
    group: '提示信息框',
    title: '提示框 · 注意',
    desc: '橙色 ::: warning 注意框',
    icon: TriangleAlert,
    keywords: ['callout', 'warn', 'warning', 'zhuyi', '注意', '警告', 'orange'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeCallout',
          attrs: { variant: 'warning', color: null, icon: null, title: '注意', noTitle: false },
          content: [{ type: 'paragraph' }],
        })
        .run()
    },
  },
  {
    id: 'callout-danger',
    group: '提示信息框',
    title: '提示框 · 警告',
    desc: '红色 ::: danger 危险框',
    icon: FileWarning,
    keywords: ['callout', 'danger', 'error', 'weixian', 'jinggao', '危险', '警告', 'red'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeCallout',
          attrs: { variant: 'danger', color: null, icon: null, title: '警告', noTitle: false },
          content: [{ type: 'paragraph' }],
        })
        .run()
    },
  },
  {
    id: 'callout-custom',
    group: '提示信息框',
    title: '自定义提示框',
    desc: '自由选择 10 色色板与图标',
    icon: Sparkles,
    keywords: ['callout', 'custom', 'zidingyi', 'color', 'icon', '自定义', '彩色'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeCallout',
          attrs: { variant: 'custom', color: 'cyan', icon: 'flag', title: '重点说明', noTitle: false },
          content: [{ type: 'paragraph' }],
        })
        .run()
    },
  },
  {
    id: 'callout-plain',
    group: '提示信息框',
    title: '纯背景框（无标题）',
    desc: '无标题无图标纯色背景容器（::: purple）',
    icon: Square,
    keywords: ['callout', 'plain', 'notitle', 'bg', 'color', 'purple', 'blue', 'chunbeijing', 'wubiaoti', 'sekuai', '纯背景', '无标题', '色块', '背景框'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeCallout',
          attrs: { variant: 'custom', color: 'purple', icon: null, title: '', noTitle: true },
          content: [{ type: 'paragraph' }],
        })
        .run()
    },
  },

  // 代码与图表
  {
    id: 'code-block',
    group: '代码与图表',
    title: '代码块',
    desc: '支持语言、文件名与高亮行',
    icon: Code2,
    keywords: ['code', 'codeblock', 'daima', '代码', '代码块', 'ts', 'java'],
    action: (editor, range) => {
      editor.chain().focus().deleteRange(range).setCodeBlock({ language: 'ts' }).run()
    },
  },
  {
    id: 'mermaid',
    group: '代码与图表',
    title: 'Mermaid 图表',
    desc: '流程图、时序图与状态图',
    icon: Workflow,
    keywords: ['mermaid', 'diagram', 'chart', 'liucheng', 'shixu', '流程图', '时序图', '图表'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeMermaid',
          attrs: { code: MERMAID_TEMPLATES[0]!.code },
        })
        .run()
    },
  },
  {
    id: 'math-block',
    group: '代码与图表',
    title: '块级公式',
    desc: 'KaTeX 独立数学公式 $$',
    icon: Sigma,
    keywords: ['math', 'katex', 'latex', 'formula', 'gongshi', '公式', '数学'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeMathBlock',
          attrs: { latex: 'E = mc^2' },
        })
        .run()
    },
  },
  {
    id: 'code-group',
    group: '代码与图表',
    title: '多标签代码组',
    desc: '::: code-group 选项卡代码',
    icon: Layers,
    keywords: ['code-group', 'codegroup', 'tabs', 'daimazu', '代码组', '标签'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeRawBlock',
          attrs: { blockType: 'code-group', rawMarkdown: DEFAULT_CODE_GROUP_MARKDOWN },
        })
        .run()
    },
  },

  // 排版与表格
  {
    id: 'details',
    group: '排版与表格',
    title: '折叠详情',
    desc: '::: details 可展开折叠块',
    icon: ChevronRightSquare,
    keywords: ['details', 'collapse', 'toggle', 'zhedie', 'xiangqing', '折叠', '详情'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeDetails',
          attrs: { title: '点击展开详情' },
          content: [{ type: 'paragraph' }],
        })
        .run()
    },
  },
  {
    id: 'theorem',
    group: '排版与表格',
    title: '定理块',
    desc: '::: theorem 学术定义或结论',
    icon: BookOpen,
    keywords: ['theorem', 'dingli', 'dingyi', '定理', '定义', '引理'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeTheorem',
          attrs: { title: '定理' },
          content: [{ type: 'paragraph' }],
        })
        .run()
    },
  },
  {
    id: 'align-center',
    group: '排版与表格',
    title: '对齐容器',
    desc: '::: center / right / left / justify',
    icon: AlignCenter,
    keywords: ['align', 'center', 'right', 'duiqi', 'juzhong', '对齐', '居中', '右对齐'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeAlign',
          attrs: { align: 'center' },
          content: [{ type: 'paragraph' }],
        })
        .run()
    },
  },
  {
    id: 'table',
    group: '排版与表格',
    title: '表格',
    desc: '插入 3×3 Markdown 表格',
    icon: Table2,
    keywords: ['table', 'grid', 'biaoge', '表格'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertTable({ rows: 3, cols: 3, withHeaderRow: true })
        .run()
    },
  },
  {
    id: 'card-list',
    group: '排版与表格',
    title: '卡片列表',
    desc: '::: cardList YAML 导航卡片',
    icon: LayoutGrid,
    keywords: ['card', 'cardlist', 'kapian', '卡片', '导航卡片'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeRawBlock',
          attrs: { blockType: 'cardList', rawMarkdown: DEFAULT_CARD_LIST_MARKDOWN },
        })
        .run()
    },
  },
  {
    id: 'card-img-list',
    group: '排版与表格',
    title: '图文卡片列表',
    desc: '::: cardImgList 画廊图文卡片',
    icon: LayoutGrid,
    keywords: ['cardimg', 'cardimglist', 'tuwen', '图文', '画廊卡片'],
    action: (editor, range) => {
      editor
        .chain()
        .focus()
        .deleteRange(range)
        .insertContent({
          type: 'zhigeRawBlock',
          attrs: { blockType: 'cardImgList', rawMarkdown: DEFAULT_CARD_IMG_LIST_MARKDOWN },
        })
        .run()
    },
  },

  // 媒体
  {
    id: 'upload-image',
    group: '媒体',
    title: '上传图片',
    desc: '支持 PNG / JPEG / GIF / WEBP',
    icon: ImagePlus,
    keywords: ['image', 'img', 'pic', 'upload', 'tupian', '图片', '上传'],
    action: (editor, range) => {
      editor.chain().focus().deleteRange(range).run()
      emit('upload-image')
    },
  },
])

/** 经关键词过滤后的扁平命令数组 */
const filteredCommands = computed<SlashCommandItem[]>(() => {
  const kw = props.query.trim().toLowerCase()
  if (!kw) return ALL_COMMANDS.value
  return ALL_COMMANDS.value.filter(
    (item) =>
      item.title.toLowerCase().includes(kw) ||
      item.desc.toLowerCase().includes(kw) ||
      item.group.toLowerCase().includes(kw) ||
      item.keywords.some((k) => k.toLowerCase().includes(kw)),
  )
})

/** 按分组整理的渲染结构（同时保留每项在扁平列表中的下标以便键盘高亮） */
const groupedCommands = computed<
  Array<{ group: SlashGroup; items: Array<{ item: SlashCommandItem; flatIndex: number }> }>
>(() => {
  const buckets = new Map<SlashGroup, Array<{ item: SlashCommandItem; flatIndex: number }>>()
  filteredCommands.value.forEach((item, flatIndex) => {
    const arr = buckets.get(item.group) ?? []
    arr.push({ item, flatIndex })
    buckets.set(item.group, arr)
  })
  return GROUP_ORDER.filter((g) => buckets.has(g)).map((g) => ({
    group: g,
    items: buckets.get(g) ?? [],
  }))
})

/** 计算浮层定位样式（含右边缘与底边缘自适应防溢出） */
const floatingStyle = computed<CSSProperties>(() => {
  if (!props.coords) return { display: 'none' }
  const menuWidth = 288
  const maxMenuHeight = 360
  const vw = typeof window !== 'undefined' ? window.innerWidth : 1280
  const vh = typeof window !== 'undefined' ? window.innerHeight : 800

  let left = props.coords.left
  if (left + menuWidth > vw - 16) {
    left = Math.max(12, vw - menuWidth - 16)
  }

  let top = props.coords.bottom + 8
  if (top + maxMenuHeight > vh - 16 && props.coords.top > maxMenuHeight + 16) {
    top = Math.max(12, props.coords.top - maxMenuHeight - 8)
  }

  return {
    left: `${Math.round(left)}px`,
    top: `${Math.round(top)}px`,
  }
})

/**
 * 执行指定下标的命令并关闭浮层。
 *
 * @param flatIndex 扁平过滤列表中的命令下标
 */
function selectItem(flatIndex: number): void {
  const item = filteredCommands.value[flatIndex]
  if (!item || !props.editor || !props.range) return
  const editor = props.editor
  const range = { ...props.range }
  emit('close')
  item.action(editor, range)
}

/**
 * 确保键盘高亮项始终滚动至可视区域内。
 */
async function scrollActiveIntoView(): Promise<void> {
  await nextTick()
  const el = menuRef.value?.querySelector<HTMLElement>('.zg-ve-slash-item.is-active')
  el?.scrollIntoView({ block: 'nearest' })
}

/**
 * 供父组件 `handleKeyDown` 调用的键盘拦截处理器。
 *
 * @param event 原生键盘事件
 * @returns 已消费该事件时返回 `true`
 */
function handleKeyDown(event: KeyboardEvent): boolean {
  if (!props.open) return false
  const total = filteredCommands.value.length

  if (event.key === 'Escape') {
    event.preventDefault()
    emit('close')
    return true
  }

  if (total === 0) return false

  if (event.key === 'ArrowDown') {
    event.preventDefault()
    activeIndex.value = (activeIndex.value + 1) % total
    void scrollActiveIntoView()
    return true
  }

  if (event.key === 'ArrowUp') {
    event.preventDefault()
    activeIndex.value = (activeIndex.value - 1 + total) % total
    void scrollActiveIntoView()
    return true
  }

  if (event.key === 'Enter') {
    event.preventDefault()
    selectItem(activeIndex.value)
    return true
  }

  return false
}

/**
 * 点击菜单外部时自动关闭浮层。
 *
 * @param event 鼠标按下事件
 */
function handleOutsideClick(event: MouseEvent): void {
  if (!props.open) return
  if (menuRef.value && event.target instanceof Node && !menuRef.value.contains(event.target)) {
    emit('close')
  }
}

watch(
  () => [props.query, props.open],
  () => {
    activeIndex.value = 0
  },
)

onMounted(() => {
  document.addEventListener('mousedown', handleOutsideClick)
})

onBeforeUnmount(() => {
  document.removeEventListener('mousedown', handleOutsideClick)
})

defineExpose({
  handleKeyDown,
})
</script>

<template>
  <Teleport to="body">
    <div
      v-if="open && coords"
      ref="menuRef"
      class="zg-ve-slash-menu"
      :style="floatingStyle"
      role="listbox"
      aria-label="插入块菜单"
      @mousedown.prevent
    >
      <div v-if="groupedCommands.length === 0" class="zg-ve-slash-empty">
        未找到匹配「{{ query }}」的块类型
      </div>

      <template v-else>
        <div
          v-for="section in groupedCommands"
          :key="section.group"
          class="zg-ve-slash-group"
        >
          <div class="zg-ve-slash-group-label">{{ section.group }}</div>
          <button
            v-for="entry in section.items"
            :key="entry.item.id"
            type="button"
            class="zg-ve-slash-item"
            :class="{ 'is-active': entry.flatIndex === activeIndex }"
            role="option"
            :aria-selected="entry.flatIndex === activeIndex"
            @mouseenter="activeIndex = entry.flatIndex"
            @click="selectItem(entry.flatIndex)"
          >
            <span class="zg-ve-slash-icon">
              <component :is="entry.item.icon" :size="15" />
            </span>
            <span class="zg-ve-slash-meta">
              <span class="zg-ve-slash-title">{{ entry.item.title }}</span>
              <span class="zg-ve-slash-desc">{{ entry.item.desc }}</span>
            </span>
          </button>
        </div>
      </template>
    </div>
  </Teleport>
</template>
