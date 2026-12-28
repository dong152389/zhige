/**
 * 知阁 Tiptap v3 可视化编辑器共享常量定义。
 * 统一维护提示框色板、内置图标白名单、预设语义、代码语言选项、Mermaid 模板与斜杠命令元数据。
 */

/** 提示信息框支持的命名色板条目 */
export interface CalloutColorOption {
  /** 色板名称（写入 Markdown 与 CSS 变量 `--zg-palette-*`） */
  name: string
  /** 中文展示名称 */
  label: string
}

/** 提示信息框预设语义类型 */
export type CalloutVariant = 'tip' | 'info' | 'note' | 'warning' | 'danger' | 'custom'

/** 对齐容器支持的对齐方向 */
export type AlignDirection = 'left' | 'center' | 'right' | 'justify'

/** 复杂扩展兜底块支持的容器类型 */
export type RawBlockType = 'code-group' | 'cardList' | 'cardImgList'

/** 代码块常用语言选项 */
export interface CodeLanguageOption {
  /** 标准化语言标识 */
  value: string
  /** 下拉展示名称 */
  label: string
}

/** Mermaid 图表快速模板定义 */
export interface MermaidTemplate {
  /** 模板标识 */
  id: 'flowchart' | 'sequence' | 'state'
  /** 中文按钮文案 */
  label: string
  /** Mermaid 示例代码 */
  code: string
}

/** 提示信息框预设默认标题映射（与 renderer.ts 保持一致） */
export const CALLOUT_DEFAULT_LABELS: Record<Exclude<CalloutVariant, 'custom'>, string> = {
  tip: '提示',
  info: '说明',
  note: '笔记',
  warning: '注意',
  danger: '警告',
}

/** 提示信息框预设默认色板映射（与 renderer.ts 保持一致） */
export const CALLOUT_PRESET_COLORS: Record<Exclude<CalloutVariant, 'custom'>, string> = {
  note: 'purple',
  tip: 'green',
  info: 'blue',
  warning: 'orange',
  danger: 'red',
}

/** 提示信息框预设默认图标映射（与 renderer.ts 保持一致） */
export const CALLOUT_PRESET_ICONS: Record<Exclude<CalloutVariant, 'custom'>, string> = {
  note: 'note',
  tip: 'bulb',
  info: 'info',
  warning: 'warn',
  danger: 'x',
}

/** 提示信息框 10 色命名色板（与 tokens.css `--zg-palette-*` 一一对应） */
export const CALLOUT_COLOR_OPTIONS: CalloutColorOption[] = [
  { name: 'blue', label: '钴蓝' },
  { name: 'green', label: '翠绿' },
  { name: 'orange', label: '琥珀' },
  { name: 'red', label: '绯红' },
  { name: 'purple', label: '紫罗兰' },
  { name: 'cyan', label: '湖青' },
  { name: 'yellow', label: '明黄' },
  { name: 'pink', label: '玫粉' },
  { name: 'gray', label: '石板灰' },
  { name: 'black', label: '曜石黑' },
]

/** 提示信息框支持的命名色板集合（含 grey 别名兼容） */
export const CALLOUT_COLOR_NAMES = new Set<string>([
  ...CALLOUT_COLOR_OPTIONS.map((item) => item.name),
  'grey',
])

/** 提示信息框内置图标白名单（与 renderer.ts / reader-prose.css `.zg-icon-*` 完全一致） */
export const CALLOUT_ICON_NAMES: readonly string[] = [
  'flag',
  'warn',
  'info',
  'check',
  'star',
  'pin',
  'fire',
  'bulb',
  'note',
  'question',
  'heart',
  'zap',
  'bell',
  'book',
  'code',
  'clock',
  'link',
  'bookmark',
  'shield',
  'x',
]

/** 内置图标白名单查询集合 */
export const CALLOUT_ICON_NAME_SET = new Set<string>(CALLOUT_ICON_NAMES)

/** 对齐容器方向下拉与按钮选项 */
export const ALIGN_OPTIONS: Array<{ value: AlignDirection; label: string }> = [
  { value: 'left', label: '左对齐' },
  { value: 'center', label: '居中' },
  { value: 'right', label: '右对齐' },
  { value: 'justify', label: '两端对齐' },
]

/** 增强代码块内置常用语言列表 */
export const CODE_LANGUAGE_OPTIONS: CodeLanguageOption[] = [
  { value: '', label: '纯文本' },
  { value: 'ts', label: 'TypeScript' },
  { value: 'js', label: 'JavaScript' },
  { value: 'vue', label: 'Vue' },
  { value: 'html', label: 'HTML' },
  { value: 'css', label: 'CSS' },
  { value: 'json', label: 'JSON' },
  { value: 'java', label: 'Java' },
  { value: 'python', label: 'Python' },
  { value: 'go', label: 'Go' },
  { value: 'rust', label: 'Rust' },
  { value: 'sql', label: 'SQL' },
  { value: 'bash', label: 'Bash / Shell' },
  { value: 'yaml', label: 'YAML' },
  { value: 'xml', label: 'XML' },
  { value: 'toml', label: 'TOML' },
  { value: 'dockerfile', label: 'Dockerfile' },
  { value: 'nginx', label: 'Nginx' },
  { value: 'diff', label: 'Diff' },
  { value: 'markdown', label: 'Markdown' },
]

/** Mermaid 预设图表模板 */
export const MERMAID_TEMPLATES: MermaidTemplate[] = [
  {
    id: 'flowchart',
    label: '流程图',
    code: `flowchart LR
  A["开始"] --> B{"条件判断"}
  B -- "是" --> C["执行处理"]
  B -- "否" --> D["结束"]
  C --> D`,
  },
  {
    id: 'sequence',
    label: '时序图',
    code: `sequenceDiagram
  participant U as 用户
  participant S as 服务端
  participant D as 数据库
  U->>S: 发起请求
  S->>D: 查询数据
  D-->>S: 返回结果
  S-->>U: 响应 JSON`,
  },
  {
    id: 'state',
    label: '状态图',
    code: `stateDiagram-v2
  [*] --> 草稿
  草稿 --> 已发布: 发布
  已发布 --> 回收站: 删除
  回收站 --> 草稿: 恢复`,
  },
]

/** 多标签代码组默认示例 Markdown */
export const DEFAULT_CODE_GROUP_MARKDOWN = `::: code-group
\`\`\`ts [index.ts]
export function greet(name: string): string {
  return \`你好，\${name}\`
}
\`\`\`

\`\`\`bash [terminal]
npm run dev
\`\`\`
:::`

/** 普通卡片列表默认示例 Markdown */
export const DEFAULT_CARD_LIST_MARKDOWN = `::: cardList
\`\`\`yaml
- name: 知阁技术文档
  desc: 单站极简个人笔记与技术博客系统
  link: /
- name: Markdown 语法手册
  desc: 了解提示框、代码组、Mermaid 与公式写法
  link: /
\`\`\`
:::`

/** 图文卡片列表默认示例 Markdown */
export const DEFAULT_CARD_IMG_LIST_MARKDOWN = `::: cardImgList
\`\`\`yaml
- name: 图文卡片示例
  desc: 可配置封面图、标题、描述、作者与跳转链接
  link: /
  author: 知阁作者
\`\`\`
:::`

/**
 * 归一化提示信息框的强调色 CSS 表达式，保证与 tokens.css 变量及 renderer.ts 一致。
 *
 * @param color 原始颜色值（命名色板名或十六进制色值）
 * @param fallback 回退命名色板名
 * @returns 安全的 CSS 颜色表达式
 */
export function resolveCalloutAccentCss(color: string | null | undefined, fallback = 'blue'): string {
  if (!color) return `var(--zg-palette-${fallback})`
  const value = color.trim().toLowerCase()
  if (value === 'grey') return 'var(--zg-palette-gray)'
  if (CALLOUT_COLOR_NAMES.has(value)) return `var(--zg-palette-${value})`
  if (/^#?(?:[0-9a-f]{3}|[0-9a-f]{6})$/.test(value)) {
    return value.startsWith('#') ? value : `#${value}`
  }
  return `var(--zg-palette-${fallback})`
}

/**
 * 判断字符串是否为合法的图片 MIME 类型（仅放行 PNG/JPEG/GIF/WEBP，禁止 SVG）。
 *
 * @param mime 文件 MIME 类型
 * @returns 是否允许上传
 */
export function isAllowedImageMime(mime: string): boolean {
  return (
    mime === 'image/png' ||
    mime === 'image/jpeg' ||
    mime === 'image/gif' ||
    mime === 'image/webp'
  )
}
