import MarkdownIt, {
  type Env,
  type MarkdownIt as MarkdownItInstance,
  type StateBlock,
  type Token,
} from 'markdown-it'
import katex from 'katex'
import 'katex/dist/katex.min.css'
import DOMPurify, { type Config as DOMPurifyConfig } from 'dompurify'
import type { TocItem } from '@/types/doc'
import { highlightCodeToLines, shikiReadyVersion } from '@/markdown/shiki'
import { preprocessLegacyMarkdown } from '@/markdown/legacy-compat'

export { shikiReadyVersion }

/** Markdown 渲染管线输出结果，包含清洗后的安全 HTML 与 H2-H4 大纲列表 */
export interface RenderMarkdownResult {
  html: string
  toc: TocItem[]
}

/** 围栏代码块 info 字符串解析结果 */
interface ParsedFenceMeta {
  lang: string
  label: string
  highlightLines: Set<number>
}

/** 代码组单个标签页配置 */
interface CodeGroupTabItem {
  label: string
  lang: string
  content: string
  highlightLines: Set<number>
}

/** 知阁 Markdown 渲染上下文环境，用于在解析过程中收集大纲与去重锚点 */
interface ZhigeRenderEnv extends Env {
  toc: TocItem[]
  slugCounts: Map<string, number>
}

/** 信息框容器预设类型与默认中文标题映射 */
const CALLOUT_LABELS: Record<string, string> = {
  tip: '提示',
  info: '说明',
  note: '笔记',
  warning: '注意',
  danger: '警告',
  details: '详情',
  theorem: '定理',
}

/** 信息框容器预设对应的新版样式色板名 */
const CALLOUT_PRESET_COLORS: Record<string, string> = {
  note: 'purple',
  tip: 'green',
  info: 'blue',
  warning: 'orange',
  danger: 'red',
}

/** 信息框容器预设在新版样式下的默认图标名 */
const CALLOUT_PRESET_ICONS: Record<string, string> = {
  note: 'note',
  tip: 'bulb',
  info: 'info',
  warning: 'warn',
  danger: 'x',
}

/** 信息框容器支持的命名色板（与 tokens.css 中 --zg-palette-* 对应） */
const CALLOUT_COLOR_NAMES = new Set([
  'black', 'gray', 'grey', 'blue', 'green', 'orange', 'red', 'purple', 'cyan', 'yellow', 'pink',
])

/** 信息框容器内置图标名白名单（对应 reader-prose.css 中的 .zg-icon-* 掩码） */
const CALLOUT_ICON_NAMES = new Set([
  'flag', 'warn', 'info', 'check', 'star', 'pin', 'fire', 'bulb', 'note', 'question',
  'heart', 'zap', 'bell', 'book', 'code', 'clock', 'link', 'bookmark', 'shield', 'x',
])

/** 新版信息框容器选项：支持 `{color=blue,icon=flag,title="标题",notitle}` */
interface CalloutOptions {
  color?: string
  icon?: string
  title?: string
  notitle: boolean
}

/** 禁止出现在内联 style 属性中的危险 CSS 片段正则 */
const SAFE_STYLE_FORBID_RE = /url\s*\(|expression\s*\(|@import|javascript:|behavior\s*:|position\s*:\s*(?:fixed|sticky)/i

/** 标记 DOMPurify 安全钩子是否已注册，避免重复挂载 */
let purifyHookRegistered = false

/** 注册 DOMPurify 属性过滤钩子，阻断危险 style 与 javascript:/vbscript:/data: 协议链接 */
function ensurePurifyHook(): void {
  if (purifyHookRegistered) return
  purifyHookRegistered = true
  DOMPurify.addHook('uponSanitizeAttribute', (_node, data) => {
    if (data.attrName === 'style' && data.attrValue) {
      if (SAFE_STYLE_FORBID_RE.test(data.attrValue)) {
        data.attrValue = ''
      }
    }
    if (data.attrName === 'href' && data.attrValue) {
      const normalized = data.attrValue.trim().toLowerCase()
      if (normalized.startsWith('javascript:') || normalized.startsWith('vbscript:') || normalized.startsWith('data:')) {
        data.attrValue = ''
      }
    }
  })
}

/** 全站 DOMPurify 严格白名单清洗配置 */
const PURIFY_CONFIG: DOMPurifyConfig = {
  USE_PROFILES: { html: true, mathMl: true, svg: true, svgFilters: true },
  ADD_TAGS: ['details', 'summary', 'input', 'kbd', 'mark'],
  ADD_ATTR: [
    'id',
    'class',
    'style',
    'href',
    'target',
    'rel',
    'title',
    'alt',
    'src',
    'open',
    'type',
    'checked',
    'disabled',
    'role',
    'tabindex',
    'aria-label',
    'aria-hidden',
    'aria-selected',
    'aria-controls',
    'data-line',
    'data-tab-index',
    'data-mermaid',
    'data-copy-code',
    'data-lang',
    'controls',
    'preload',
    'playsinline',
  ],
  FORBID_TAGS: [
    'script',
    'iframe',
    'frame',
    'frameset',
    'object',
    'embed',
    'applet',
    'base',
    'form',
    'textarea',
    'select',
    'option',
    'link',
    'meta',
    'style',
  ],
  FORBID_ATTR: ['onerror', 'onload', 'onclick', 'onmouseover', 'onfocus', 'onblur', 'onchange', 'onsubmit'],
  ALLOW_DATA_ATTR: false,
}

/**
 * 对文本执行基础 HTML 实体转义。
 *
 * @param raw 原始文本
 * @returns 转义后的安全文本
 */
function escapeHtml(raw: string): string {
  return raw
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

/**
 * 将 UTF-8 字符串编码为 Base64（用于 Mermaid 源码安全透传至 data 属性）。
 *
 * @param raw 原始 UTF-8 字符串
 * @returns Base64 编码结果
 */
function encodeBase64Utf8(raw: string): string {
  const bytes = new TextEncoder().encode(raw)
  let binary = ''
  for (let i = 0; i < bytes.length; i += 1) {
    binary += String.fromCharCode(bytes[i]!)
  }
  return btoa(binary)
}

/**
 * 解析代码块 info 字符串，例如：`java{1,3-5} [Demo.java]`。
 *
 * @param rawInfo 围栏代码块语言标识与元信息字符串
 * @returns 解析出的语言名、标题标签与高亮行号集合
 */
function parseFenceMeta(rawInfo: string): ParsedFenceMeta {
  const trimmed = rawInfo.trim()
  let label = ''
  const withoutLabel = trimmed.replace(/\[([^\]]+)\]/, (_m, matched: string) => {
    label = matched.trim()
    return ' '
  })

  const highlightLines = new Set<number>()
  const withoutHighlight = withoutLabel.replace(/\{([\d,\s-]+)\}/, (_m, spec: string) => {
    for (const part of spec.split(',')) {
      const piece = part.trim()
      if (!piece) continue
      const range = piece.split('-').map((n) => Number.parseInt(n.trim(), 10))
      if (range.length === 1 && Number.isFinite(range[0]) && range[0]! > 0) {
        highlightLines.add(range[0]!)
      } else if (
        range.length === 2 &&
        Number.isFinite(range[0]) &&
        Number.isFinite(range[1]) &&
        range[0]! > 0 &&
        range[1]! >= range[0]!
      ) {
        const end = Math.min(range[1]!, range[0]! + 500)
        for (let ln = range[0]!; ln <= end; ln += 1) {
          highlightLines.add(ln)
        }
      }
    }
    return ' '
  })

  const lang = withoutHighlight.trim().split(/\s+/)[0]?.toLowerCase() ?? ''
  return {
    lang,
    label,
    highlightLines,
  }
}

/**
 * 生成稳定的标题锚点 id，支持中文与重名自动去重。
 *
 * @param title 标题纯文本
 * @param slugCounts 当前文档已使用的锚点计数映射
 * @returns 唯一锚点 ID
 */
function slugifyHeading(title: string, slugCounts: Map<string, number>): string {
  const base = title
    .trim()
    .toLowerCase()
    .replace(/[\s]+/g, '-')
    .replace(/[^\p{L}\p{N}_-]+/gu, '')
    .replace(/-+/g, '-')
    .replace(/^-|-$/g, '') || 'section'

  const prev = slugCounts.get(base) ?? 0
  slugCounts.set(base, prev + 1)
  return prev === 0 ? base : `${base}-${prev}`
}

/**
 * 将代码正文渲染为带行号与高亮标记的 `<pre><code>` HTML 片段。
 *
 * @param code 原始代码字符串
 * @param lang 标准化前或后的语言标识
 * @param highlightLines 需要高亮的行号集合（从 1 开始）
 * @returns `<pre><code>...</code></pre>` HTML 字符串
 */
function renderCodeLinesHtml(code: string, lang: string, highlightLines: Set<number>): string {
  const trimmedCode = code.replace(/\n$/, '')
  const shikiLines = highlightCodeToLines(trimmedCode, lang)
  const lines = shikiLines ?? trimmedCode.split('\n').map((line) => escapeHtml(line))

  const rows = lines
    .map((lineHtml, idx) => {
      const lineNo = idx + 1
      const isHighlighted = highlightLines.has(lineNo)
      const cls = isHighlighted ? 'code-line zg-line-highlight is-highlighted' : 'code-line'
      const body = lineHtml === '' ? ' ' : lineHtml
      return `<span class="${cls}"><span class="code-line-num">${lineNo}</span><span class="code-line-content">${body}</span></span>`
    })
    .join('')

  return `<pre><code>${rows}</code></pre>`
}

/**
 * 生成代码块右上角复制按钮 HTML。
 *
 * @returns 复制按钮 HTML 字符串
 */
function renderCopyButtonHtml(): string {
  return (
    `<button type="button" class="code-copy-btn" data-copy-code="true" aria-label="复制代码">` +
    `<span class="code-copy-label">复制</span>` +
    `</button>`
  )
}

/**
 * 渲染统一代码卡片 HTML（Mermaid 代码块输出占位节点等待前端异步渲染）。
 *
 * @param code 代码正文
 * @param meta 解析后的代码块元信息
 * @param sourceLine 可选的源码起始行号（从 1 开始）
 * @returns 代码卡片或 Mermaid 占位容器 HTML
 */
function renderCodeCardHtml(
  code: string,
  meta: ParsedFenceMeta,
  sourceLine?: number,
): string {
  const lineAttr = sourceLine ? ` data-line="${sourceLine}"` : ''

  if (meta.lang === 'mermaid') {
    const encoded = encodeBase64Utf8(code.replace(/\n$/, ''))
    return (
      `<div class="zg-mermaid"${lineAttr} data-mermaid="${encoded}">` +
      `<div class="zg-mermaid-loading">正在渲染 Mermaid 图表…</div>` +
      `</div>`
    )
  }

  const badgeText = meta.label || meta.lang || 'text'
  const langAttr = meta.lang ? ` data-lang="${escapeHtml(meta.lang)}"` : ''

  return (
    `<div class="zg-code-card code-card"${lineAttr}${langAttr}>` +
    `<div class="code-card-header">` +
    `<span class="code-card-lang">${escapeHtml(badgeText)}</span>` +
    renderCopyButtonHtml() +
    `</div>` +
    renderCodeLinesHtml(code, meta.lang, meta.highlightLines) +
    `</div>`
  )
}

/**
 * 解析 `::: code-group` 块内部的所有围栏代码块为标签页列表。
 *
 * @param rawBlock 代码组内部原始文本
 * @returns 解析出的代码标签页条目数组
 */
function parseCodeGroupItems(rawBlock: string): CodeGroupTabItem[] {
  const items: CodeGroupTabItem[] = []
  const lines = rawBlock.split('\n')
  let idx = 0

  while (idx < lines.length) {
    const line = lines[idx] ?? ''
    const openMatch = line.match(/^ {0,3}(`{3,}|~{3,})(.*)$/)
    if (!openMatch) {
      idx += 1
      continue
    }

    const fence = openMatch[1]!
    const info = openMatch[2] ?? ''
    const meta = parseFenceMeta(info)
    const contentLines: string[] = []
    idx += 1

    const closeRe = new RegExp(`^ {0,3}${fence[0]}{${fence.length},}\\s*$`)
    while (idx < lines.length) {
      const current = lines[idx] ?? ''
      if (closeRe.test(current)) {
        idx += 1
        break
      }
      contentLines.push(current)
      idx += 1
    }

    items.push({
      label: meta.label || meta.lang || `Tab ${items.length + 1}`,
      lang: meta.lang,
      content: contentLines.join('\n'),
      highlightLines: meta.highlightLines,
    })
  }

  return items
}

/**
 * 注册 `::: code-group` 多标签代码组块级解析与渲染规则。
 *
 * @param md markdown-it 实例
 */
function codeGroupPlugin(md: MarkdownItInstance): void {
  md.block.ruler.before('fence', 'zg_code_group', (state, startLine, endLine, silent) => {
    const startPos = state.bMarks[startLine]! + state.tShift[startLine]!
    const startMax = state.eMarks[startLine]!
    const markerLine = state.src.slice(startPos, startMax).trim()

    if (!/^:{3,}\s*code-group\s*$/.test(markerLine)) {
      return false
    }
    const markerLen = markerLine.match(/^:+/)?.[0].length ?? 3

    let nextLine = startLine + 1
    let foundClosing = false
    while (nextLine < endLine) {
      const pos = state.bMarks[nextLine]! + state.tShift[nextLine]!
      const max = state.eMarks[nextLine]!
      const lineText = state.src.slice(pos, max).trim()
      const closeMatch = lineText.match(/^(:{3,})\s*$/)
      if (closeMatch && closeMatch[1]!.length >= markerLen) {
        foundClosing = true
        break
      }
      nextLine += 1
    }

    if (!foundClosing) {
      return false
    }
    if (silent) {
      return true
    }

    const innerContent = state.getLines(startLine + 1, nextLine, state.tShift[startLine]!, true)
    const token = state.push('zg_code_group', 'div', 0)
    token.block = true
    token.content = innerContent
    token.map = [startLine, nextLine + 1]
    token.markup = ':'.repeat(markerLen)

    state.line = nextLine + 1
    return true
  })

  md.renderer.rules.zg_code_group = (tokens, idx) => {
    const token = tokens[idx]!
    const sourceLine = token.map ? token.map[0] + 1 : undefined
    const lineAttr = sourceLine ? ` data-line="${sourceLine}"` : ''
    const items = parseCodeGroupItems(token.content)

    if (items.length === 0) {
      return ''
    }

    const tabsHtml = items
      .map(
        (item, i) =>
          `<button type="button" role="tab" class="zg-code-group-tab code-card-tab${i === 0 ? ' is-active' : ''}" data-tab-index="${i}" aria-selected="${i === 0 ? 'true' : 'false'}">${escapeHtml(item.label)}</button>`,
      )
      .join('')

    const panelsHtml = items
      .map(
        (item, i) =>
          `<div role="tabpanel" class="zg-code-group-panel${i === 0 ? ' is-active' : ''}" data-tab-index="${i}">` +
          renderCodeLinesHtml(item.content, item.lang, item.highlightLines) +
          `</div>`,
      )
      .join('')

    return (
      `<div class="zg-code-group zg-code-card code-card"${lineAttr}>` +
      `<div class="code-card-header">` +
      `<div class="code-card-tabs" role="tablist">${tabsHtml}</div>` +
      renderCopyButtonHtml() +
      `</div>` +
      panelsHtml +
      `</div>`
    )
  }
}

/**
 * 注册 KaTeX 行内（`$...$`）与块级（`$$...$$`）公式解析与渲染规则。
 *
 * @param md markdown-it 实例
 */
function mathPlugin(md: MarkdownItInstance): void {
  /**
   * 判断字符码是否为空格或制表符。
   *
   * @param code Unicode 字符码
   * @returns 为空格或制表符时返回 true
   */
  const isWhitespace = (code: number): boolean => code === 0x20 || code === 0x09

  md.inline.ruler.after('escape', 'math_inline', (state, silent) => {
    if (state.src.charCodeAt(state.pos) !== 0x24 /* $ */) return false
    if (state.src.charCodeAt(state.pos + 1) === 0x24 /* $$ */) return false

    const start = state.pos + 1
    if (start >= state.posMax) return false
    const firstCode = state.src.charCodeAt(start)
    if (isWhitespace(firstCode) || firstCode === 0x0a) return false

    let match = start
    while ((match = state.src.indexOf('$', match)) !== -1) {
      let backslashes = 0
      let scan = match - 1
      while (scan >= start && state.src.charCodeAt(scan) === 0x5c /* \ */) {
        backslashes += 1
        scan -= 1
      }
      if (backslashes % 2 === 1) {
        match += 1
        continue
      }

      const prevCode = state.src.charCodeAt(match - 1)
      const nextCode = match + 1 < state.posMax ? state.src.charCodeAt(match + 1) : -1
      // 避免把 "$100 和 $200" 这类货币符号误识别为公式
      if (isWhitespace(prevCode) || (nextCode >= 0x30 && nextCode <= 0x39)) {
        match += 1
        continue
      }

      const expr = state.src.slice(start, match)
      if (!expr.trim()) return false

      if (!silent) {
        const token = state.push('math_inline', 'math', 0)
        token.markup = '$'
        token.content = expr
      }
      state.pos = match + 1
      return true
    }

    return false
  })

  md.block.ruler.after('blockquote', 'math_block', (state, startLine, endLine, silent) => {
    const startPos = state.bMarks[startLine]! + state.tShift[startLine]!
    const startMax = state.eMarks[startLine]!
    if (startPos + 2 > startMax) return false
    if (state.src.slice(startPos, startPos + 2) !== '$$') return false

    const rest = state.src.slice(startPos + 2, startMax).trim()
    let nextLine = startLine
    let content = ''

    // 单行块公式：$$ E = mc^2 $$
    if (rest.endsWith('$$') && rest.length >= 2) {
      if (silent) return true
      content = rest.slice(0, -2).trim()
      const token = state.push('math_block', 'math', 0)
      token.block = true
      token.markup = '$$'
      token.content = content
      token.map = [startLine, startLine + 1]
      state.line = startLine + 1
      return true
    }

    let foundClosing = false
    while (nextLine + 1 < endLine) {
      nextLine += 1
      const pos = state.bMarks[nextLine]! + state.tShift[nextLine]!
      const max = state.eMarks[nextLine]!
      const lineStr = state.src.slice(pos, max).trim()
      if (lineStr === '$$' || lineStr.endsWith('$$')) {
        foundClosing = true
        break
      }
    }

    if (!foundClosing) return false
    if (silent) return true

    const lastPos = state.bMarks[nextLine]! + state.tShift[nextLine]!
    const lastMax = state.eMarks[nextLine]!
    const lastLine = state.src.slice(lastPos, lastMax).trim()
    const body = state.getLines(startLine + 1, nextLine, state.tShift[startLine]!, true)
    const lastFragment = lastLine === '$$' ? '' : lastLine.slice(0, -2)
    content = `${rest ? `${rest}\n` : ''}${body}${lastFragment}`.trim()

    const token = state.push('math_block', 'math', 0)
    token.block = true
    token.markup = '$$'
    token.content = content
    token.map = [startLine, nextLine + 1]
    state.line = nextLine + 1
    return true
  })

  md.renderer.rules.math_inline = (tokens, idx) => {
    const expr = tokens[idx]!.content
    return katex.renderToString(expr, {
      displayMode: false,
      throwOnError: false,
      strict: 'ignore',
      trust: false,
    })
  }

  md.renderer.rules.math_block = (tokens, idx) => {
    const token = tokens[idx]!
    const sourceLine = token.map ? token.map[0] + 1 : undefined
    const lineAttr = sourceLine ? ` data-line="${sourceLine}"` : ''
    const rendered = katex.renderToString(token.content, {
      displayMode: true,
      throwOnError: false,
      strict: 'ignore',
      trust: false,
    })
    return `<div class="zg-math-block"${lineAttr}>${rendered}</div>`
  }
}

/**
 * 注册 GFM 任务列表规则（`- [ ]` / `- [x]`）。
 *
 * @param md markdown-it 实例
 */
function taskListPlugin(md: MarkdownItInstance): void {
  md.core.ruler.after('inline', 'zg_task_lists', (state) => {
    const tokens = state.tokens
    for (let i = 2; i < tokens.length; i += 1) {
      const inlineToken = tokens[i]
      const paraOpen = tokens[i - 1]
      const listItemOpen = tokens[i - 2]
      if (
        !inlineToken ||
        !paraOpen ||
        !listItemOpen ||
        inlineToken.type !== 'inline' ||
        paraOpen.type !== 'paragraph_open' ||
        listItemOpen.type !== 'list_item_open'
      ) {
        continue
      }

      const firstChild = inlineToken.children?.[0]
      if (!firstChild || firstChild.type !== 'text') continue
      const match = firstChild.content.match(/^\[([ xX])\]\s+/)
      if (!match) continue

      const checked = match[1]!.toLowerCase() === 'x'
      firstChild.content = firstChild.content.slice(match[0].length)

      const checkboxToken = new state.Token('html_inline', '', 0)
      checkboxToken.content = `<input type="checkbox" class="zg-task-checkbox" disabled${checked ? ' checked' : ''} aria-label="${checked ? '已完成' : '未完成'}" />`
      inlineToken.children!.unshift(checkboxToken)

      listItemOpen.attrJoin('class', 'zg-task-item')

      // 向上查找所属的 bullet_list_open，标记任务列表样式
      for (let j = i - 3; j >= 0; j -= 1) {
        const candidate = tokens[j]!
        if (candidate.type === 'bullet_list_open' && candidate.level === listItemOpen.level - 1) {
          candidate.attrJoin('class', 'zg-task-list')
          break
        }
      }
    }
  })
}

/**
 * 解析信息框容器选项串，支持逗号或空白分隔与引号包裹值。
 *
 * @param raw 选项串内容，如 `color=blue,icon=flag,title="我是 标题"`
 * @returns 解析后的选项对象
 */
function parseCalloutOptions(raw: string): CalloutOptions {
  const options: CalloutOptions = { notitle: false }
  const re = /([a-zA-Z][\w-]*)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,}]+)))?/g
  let match: RegExpExecArray | null
  while ((match = re.exec(raw)) !== null) {
    const key = (match[1] ?? '').toLowerCase()
    const value = match[2] ?? match[3] ?? match[4] ?? ''
    if (key === 'color' && value) {
      options.color = value
    } else if (key === 'icon' && value) {
      options.icon = value
    } else if (key === 'title') {
      options.title = value
    } else if (key === 'notitle') {
      options.notitle = value.toLowerCase() !== 'false'
    }
  }
  return options
}

/**
 * 归一化信息框容器强调色：命名色板映射为 CSS 变量，十六进制色值直接放行，非法值回退默认色。
 *
 * @param raw 原始颜色值
 * @param fallback 回退的命名色板名
 * @returns 可安全写入内联样式的颜色表达式
 */
function resolveCalloutAccent(raw: string | undefined, fallback: string): string {
  if (!raw) return `var(--zg-palette-${fallback})`
  const value = raw.trim().toLowerCase()
  if (value === 'grey') return 'var(--zg-palette-gray)'
  if (CALLOUT_COLOR_NAMES.has(value)) return `var(--zg-palette-${value})`
  if (/^(?:#?[0-9a-f]{3}|#?[0-9a-f]{6})$/.test(value)) {
    return value.startsWith('#') ? value : `#${value}`
  }
  return `var(--zg-palette-${fallback})`
}

/**
 * 渲染信息框容器图标：内置图标输出 CSS 掩码类名，其余按 emoji / 短文本转义输出，并统一包裹徽章容器对齐视觉基线。
 *
 * @param raw 原始图标值（内置图标名或 emoji）
 * @returns 图标 HTML 片段，空值时返回空串
 */
function renderCalloutIcon(raw: string | undefined): string {
  if (!raw) return ''
  const value = raw.trim()
  if (!value) return ''
  const iconName = value.toLowerCase()
  if (CALLOUT_ICON_NAMES.has(iconName)) {
    return (
      `<span class="zg-callout-v2-icon-badge" aria-hidden="true">` +
      `<span class="zg-callout-v2-icon zg-icon zg-icon-${iconName}"></span>` +
      `</span>`
    )
  }
  const text = Array.from(value).slice(0, 8).join('')
  return (
    `<span class="zg-callout-v2-icon-badge is-emoji" aria-hidden="true">` +
    `<span class="zg-callout-v2-emoji">${escapeHtml(text)}</span>` +
    `</span>`
  )
}

/**
 * 渲染新版信息框容器（通用 `::: {color=blue,icon=flag}`、位置语法 `::: red flag 标题` 与预设 + 选项）。
 *
 * @param params 渲染参数：预设类型、行内标题、选项与行号属性
 * @returns 开闭标签 HTML 片段
 */
function renderCalloutV2(params: {
  presetType?: string
  bareTitle: string
  options: CalloutOptions
  lineAttr: string
}): { open: string; close: string } {
  const { presetType, bareTitle, options, lineAttr } = params
  const fallbackColor = presetType ? (CALLOUT_PRESET_COLORS[presetType] ?? 'blue') : 'blue'
  const accent = resolveCalloutAccent(options.color, fallbackColor)
  const iconRaw = options.icon ?? (presetType ? CALLOUT_PRESET_ICONS[presetType] : undefined)
  const icon = renderCalloutIcon(iconRaw)
  const title = options.notitle
    ? ''
    : (options.title ?? bareTitle).trim() || (presetType ? (CALLOUT_LABELS[presetType] ?? '') : '')
  const hasHeader = !options.notitle && Boolean(title || icon)
  const header = hasHeader
    ? `<div class="zg-callout-v2-header">${icon}${title ? `<span class="zg-callout-v2-title">${escapeHtml(title)}</span>` : ''}</div>`
    : ''
  const containerClass = hasHeader ? 'zg-callout-v2' : 'zg-callout-v2 zg-callout-v2-notitle'
  return {
    open: `<div class="${containerClass}" style="--zg-callout-accent:${accent}"${lineAttr}>${header}<div class="zg-callout-v2-body">`,
    close: '</div></div>\n',
  }
}

/**
 * 在 token 流中回溯查找当前闭合容器对应的起始 token 的 info 内容。
 *
 * @param tokens 全部 token 列表
 * @param idx 闭合 token 下标
 * @returns 对应起始 token 的 info 字符串
 */
function findContainerOpenInfo(tokens: Token[], idx: number): string {
  const closeType = tokens[idx]?.type ?? ''
  if (!closeType.endsWith('_close')) return ''
  const openType = closeType.replace(/_close$/, '_open')
  let depth = 0
  for (let i = idx - 1; i >= 0; i -= 1) {
    const current = tokens[i]!
    if (current.type === closeType) {
      depth += 1
    } else if (current.type === openType) {
      if (depth === 0) return current.info ?? ''
      depth -= 1
    }
  }
  return ''
}

/**
 * 判断单个 token 是否可作为信息框容器的图标（内置图标名或 emoji）。
 *
 * @param token 待判断的 token
 * @returns 是否为图标 token
 */
function isCalloutIconToken(token: string): boolean {
  if (!token) return false
  if (CALLOUT_ICON_NAMES.has(token.toLowerCase())) return true
  return /\p{Extended_Pictographic}/u.test(token)
}

/**
 * 判断单个 token 是否可作为信息框容器的颜色（命名色板或十六进制色值）。
 *
 * @param token 待判断的 token
 * @returns 是否为颜色 token
 */
function isCalloutColorToken(token: string): boolean {
  if (!token) return false
  const value = token.trim().toLowerCase()
  if (CALLOUT_COLOR_NAMES.has(value)) return true
  return /^#(?:[0-9a-f]{3}|[0-9a-f]{6})$/.test(value)
}

/**
 * 去除整段文本外层成对的引号。
 *
 * @param text 原始文本
 * @returns 去引号后的文本
 */
function stripWrappingQuotes(text: string): string {
  const trimmed = text.trim()
  if (
    trimmed.length >= 2 &&
    ((trimmed.startsWith('"') && trimmed.endsWith('"')) || (trimmed.startsWith("'") && trimmed.endsWith("'")))
  ) {
    return trimmed.slice(1, -1)
  }
  return trimmed
}

/**
 * 按位置语法拆出开头的图标 token 与剩余标题：`[icon] [标题]`。
 * 若以引号开头则整段视为标题，用于规避「标题恰好以图标名开头」的歧义。
 *
 * @param rest 类型/颜色之后的剩余参数串
 * @returns 拆出的图标与标题
 */
function splitLeadingIcon(rest: string): { icon?: string; title: string } {
  const trimmed = rest.trim()
  if (!trimmed) return { title: '' }
  if (trimmed.startsWith('"') || trimmed.startsWith("'")) {
    return { title: stripWrappingQuotes(trimmed) }
  }
  const match = trimmed.match(/^(\S+)(?:\s+([\s\S]*))?$/)
  const first = match?.[1] ?? ''
  if (!isCalloutIconToken(first)) return { title: trimmed }
  return { icon: first, title: (match?.[2] ?? '').trim() }
}

/** `:::` 容器插件配置：参数校验与开闭标签渲染 */
interface ContainerPluginOptions {
  validate: (params: string, markup: string) => boolean
  render: (tokens: Token[], idx: number) => string
}

/**
 * 注册支持嵌套的 `:::` 容器块规则。
 * 与 markdown-it-container 的差异：向下寻找闭合行时会统计嵌套的 `:::` 容器深度，
 * 并跳过围栏代码块内部的 `:::` 行，使外层容器（如 `::: theorem`）内嵌套
 * `::: right` 等容器时能够正确配对闭合。
 *
 * @param md markdown-it 实例
 * @param name 容器名（决定块规则名 `container_<name>` 与开闭 token 类型）
 * @param options 参数校验与渲染回调
 */
function containerPlugin(md: MarkdownItInstance, name: string, options: ContainerPluginOptions): void {
  const minMarkers = 3
  const markerChar = 0x3a
  const validate = options.validate
  const render = options.render

  /**
   * 块级容器解析规则：识别开头行、配对闭合行并递归解析容器内部内容。
   *
   * @param state markdown-it 块级解析状态
   * @param startLine 起始行号
   * @param endLine 结束行号
   * @param silent 是否仅做校验不消费 token
   * @returns 是否成功匹配并解析容器
   */
  function container(state: StateBlock, startLine: number, endLine: number, silent: boolean): boolean {
    let pos: number
    let start = state.bMarks[startLine]! + state.tShift[startLine]!
    let max = state.eMarks[startLine]!

    if (state.src.charCodeAt(start) !== markerChar) return false

    for (pos = start + 1; pos <= max; pos += 1) {
      if (state.src.charCodeAt(pos) !== markerChar) break
    }

    const markerCount = pos - start
    if (markerCount < minMarkers) return false

    const markup = state.src.slice(start, pos)
    const params = state.src.slice(pos, max)
    if (!validate(params, markup)) return false
    if (silent) return true

    // 向下寻找匹配的闭合围栏：嵌套的带参数容器行加深层级，裸 `:::` 行逐层闭合
    let nextLine = startLine
    let depth = 1
    let autoClosed = false
    let inFence = false
    let fenceMarker = ''
    let fenceLength = 0
    for (;;) {
      nextLine += 1
      if (nextLine >= endLine) break

      start = state.bMarks[nextLine]! + state.tShift[nextLine]!
      max = state.eMarks[nextLine]!

      if (start < max && state.sCount[nextLine]! < state.blkIndent) break
      // 缩进 4 空格以上属于缩进代码块，不参与围栏与容器判定
      if (state.sCount[nextLine]! - state.blkIndent >= 4) continue

      const lineText = state.src.slice(start, max)
      if (inFence) {
        const closeMatch = lineText.match(/^(`{3,}|~{3,})[ \t]*$/)
        if (closeMatch && closeMatch[1]![0] === fenceMarker && closeMatch[1]!.length >= fenceLength) {
          inFence = false
        }
        continue
      }
      const openFence = lineText.match(/^(`{3,}|~{3,})/)
      if (openFence) {
        inFence = true
        fenceMarker = openFence[1]![0]!
        fenceLength = openFence[1]!.length
        continue
      }
      if (state.src.charCodeAt(start) !== markerChar) continue

      for (pos = start + 1; pos <= max; pos += 1) {
        if (state.src.charCodeAt(pos) !== markerChar) break
      }

      const count = pos - start
      if (count < minMarkers) continue

      const tail = state.src.slice(pos, max).trim()
      if (tail.length === 0) {
        if (count < markerCount) continue
        depth -= 1
        if (depth === 0) {
          autoClosed = true
          break
        }
      } else {
        depth += 1
      }
    }

    const oldParent = state.parentType
    const oldLineMax = state.lineMax
    state.parentType = 'container'
    state.lineMax = nextLine

    const tokenOpen = state.push(`container_${name}_open`, 'div', 1)
    tokenOpen.markup = markup
    tokenOpen.block = true
    tokenOpen.info = params
    tokenOpen.map = [startLine, nextLine]

    state.md.block.tokenize(state, startLine + 1, nextLine)

    const tokenClose = state.push(`container_${name}_close`, 'div', -1)
    tokenClose.markup = state.src.slice(start, pos)
    tokenClose.block = true

    state.parentType = oldParent
    state.lineMax = oldLineMax
    state.line = nextLine + (autoClosed ? 1 : 0)

    return true
  }

  md.block.ruler.before('fence', `container_${name}`, container, {
    alt: ['paragraph', 'reference', 'blockquote', 'list'],
  })
  md.renderer.rules[`container_${name}_open`] = render
  md.renderer.rules[`container_${name}_close`] = render
}

/**
 * 注册信息框容器与新版通用信息框容器：
 * - 预设旧样式：`::: note` / `::: warning 标题` / `::: details 标题` / `::: theorem 标题`（保持经典样式兼容）
 * - 位置语法新版信息框容器：`::: [颜色/预设] [图标] [标题]`，如 `::: red flag 我是标题`、`::: danger flag 我是标题`、`::: blue`
 * - 高级选项语法：`::: {color=blue,icon=flag} 标题`、`::: warning 标题 {color=black,icon=star,notitle}`
 *
 * @param md markdown-it 实例
 */
function calloutContainersPlugin(md: MarkdownItInstance): void {
  const types = ['tip', 'info', 'note', 'warning', 'danger', 'details'] as const

  for (const type of types) {
    containerPlugin(md, type, {
      validate(params: string) {
        return new RegExp(`^${type}(?:\\s+.*)?$`).test(params.trim())
      },
      render(tokens: Token[], idx: number) {
        const token = tokens[idx]!
        const openInfo = token.nesting === 1 ? (token.info ?? '') : findContainerOpenInfo(tokens, idx)
        const match = openInfo.trim().match(new RegExp(`^${type}(?:\\s+(.*))?$`))
        const rest = (match?.[1] ?? '').trim()
        const attrMatch = type !== 'details' ? rest.match(/^(.*?)\s*\{([^{}]*)\}\s*$/) : null
        const positional = type !== 'details' ? splitLeadingIcon(rest) : { title: rest }

        // 新版信息框容器写法：位置语法（预设 + 图标）或 `{选项}` 尾缀
        if (type !== 'details' && (attrMatch || positional.icon)) {
          if (token.nesting !== 1) return '</div></div>\n'
          let options: CalloutOptions
          let bareTitle: string
          if (attrMatch) {
            options = parseCalloutOptions(attrMatch[2] ?? '')
            bareTitle = (attrMatch[1] ?? '').trim()
            if (!options.icon) {
              const iconSplit = splitLeadingIcon(bareTitle)
              if (iconSplit.icon) {
                options.icon = iconSplit.icon
                bareTitle = iconSplit.title
              }
            }
          } else {
            options = { notitle: false, icon: positional.icon }
            bareTitle = positional.title
          }
          const sourceLine = token.map ? token.map[0] + 1 : undefined
          const lineAttr = sourceLine ? ` data-line="${sourceLine}"` : ''
          return renderCalloutV2({ presetType: type, bareTitle, options, lineAttr }).open
        }

        if (token.nesting === 1) {
          const customTitle = type === 'details' ? stripWrappingQuotes(rest) : positional.title
          const title = escapeHtml(customTitle || CALLOUT_LABELS[type] || type.toUpperCase())
          const sourceLine = token.map ? token.map[0] + 1 : undefined
          const lineAttr = sourceLine ? ` data-line="${sourceLine}"` : ''

          if (type === 'details') {
            return (
              `<details class="zg-details zg-callout zg-callout-details custom-block details"${lineAttr}>` +
              `<summary>${title}</summary>` +
              `<div class="details-body">`
            )
          }
          return (
            `<div class="zg-callout zg-callout-${type} custom-block ${type}"${lineAttr}>` +
            `<p class="custom-block-title">${title}</p>`
          )
        }
        return type === 'details' ? '</div></details>\n' : '</div>\n'
      },
    })
  }

  // 定理容器：::: theorem 标题（经典预设样式，内部可嵌套 ::: right 做来源署名）
  containerPlugin(md, 'theorem', {
    validate(params: string) {
      return /^theorem(?:\s+.*)?$/.test(params.trim())
    },
    render(tokens: Token[], idx: number) {
      const token = tokens[idx]!
      if (token.nesting !== 1) return '</div>\n'
      const match = (token.info ?? '').trim().match(/^theorem(?:\s+(.*))?$/)
      const customTitle = stripWrappingQuotes((match?.[1] ?? '').trim())
      const title = escapeHtml(customTitle || CALLOUT_LABELS.theorem || '定理')
      const sourceLine = token.map ? token.map[0] + 1 : undefined
      const lineAttr = sourceLine ? ` data-line="${sourceLine}"` : ''
      return (
        `<div class="zg-theorem custom-block theorem"${lineAttr}>` +
        `<p class="custom-block-title">${title}</p>`
      )
    },
  })

  // 通用位置语法信息框容器：::: red flag 我是标题 / ::: blue
  containerPlugin(md, 'zgcolor', {
    validate(params: string) {
      const first = params.trim().split(/\s+/)[0] ?? ''
      return isCalloutColorToken(first)
    },
    render(tokens: Token[], idx: number) {
      const token = tokens[idx]!
      if (token.nesting !== 1) return '</div></div>\n'
      const match = token.info.trim().match(/^(\S+)(?:\s+([\s\S]*))?$/)
      const colorToken = match?.[1] ?? ''
      const { icon, title } = splitLeadingIcon(match?.[2] ?? '')
      const sourceLine = token.map ? token.map[0] + 1 : undefined
      const lineAttr = sourceLine ? ` data-line="${sourceLine}"` : ''
      return renderCalloutV2({
        bareTitle: title,
        options: { color: colorToken, icon, notitle: false },
        lineAttr,
      }).open
    },
  })

  // 高级选项语法信息框容器：::: {color=blue,icon=flag} 我是标题
  containerPlugin(md, 'zgcallout', {
    validate(params: string) {
      return /^\{[^{}]*\}/.test(params.trim())
    },
    render(tokens: Token[], idx: number) {
      const token = tokens[idx]!
      if (token.nesting !== 1) return '</div></div>\n'
      const match = token.info.trim().match(/^\{([^{}]*)\}\s*(.*)$/)
      const options = parseCalloutOptions(match?.[1] ?? '')
      let bareTitle = (match?.[2] ?? '').trim()
      if (!options.icon) {
        const iconSplit = splitLeadingIcon(bareTitle)
        if (iconSplit.icon) {
          options.icon = iconSplit.icon
          bareTitle = iconSplit.title
        }
      }
      const sourceLine = token.map ? token.map[0] + 1 : undefined
      const lineAttr = sourceLine ? ` data-line="${sourceLine}"` : ''
      return renderCalloutV2({ bareTitle, options, lineAttr }).open
    },
  })
}

/**
 * 注册布局容器：`::: center`（居中）、`::: right`（右对齐）、`::: left`（左对齐）、`::: justify`（两端对齐）。
 * 仅按容器名精确匹配、不支持附加参数与标题，内部可正常书写任意 Markdown 内容。
 *
 * @param md markdown-it 实例
 */
function layoutContainersPlugin(md: MarkdownItInstance): void {
  const layouts = ['center', 'right', 'left', 'justify'] as const

  for (const align of layouts) {
    containerPlugin(md, align, {
      validate(params: string) {
        return params.trim() === align
      },
      render(tokens: Token[], idx: number) {
        const token = tokens[idx]!
        if (token.nesting !== 1) return '</div>\n'
        const sourceLine = token.map ? token.map[0] + 1 : undefined
        const lineAttr = sourceLine ? ` data-line="${sourceLine}"` : ''
        return `<div class="zg-layout zg-layout-${align}"${lineAttr}>`
      },
    })
  }
}

/** 普通卡片列表单项配置（来自 cardList 容器内的 YAML 列表项） */
interface CardListItem {
  /** 卡片标题 */
  name: string
  /** 卡片简介 */
  desc: string
  /** 头像地址（可选，仅允许 http(s) 或站内绝对路径） */
  avatar?: string
  /** 跳转链接（可选，仅允许 http(s) 或站内绝对路径） */
  link?: string
  /** 卡片背景色（可选，支持十六进制 / rgb / hsl / CSS 变量 / 颜色关键字） */
  bgColor?: string
  /** 卡片文字色（可选，未提供时按背景色自动计算对比色） */
  textColor?: string
}

/** 图文卡片列表单项配置（来自 cardImgList 容器内的 YAML 列表项） */
interface CardImgListItem {
  /** 封面图地址（可选，仅允许 http(s) 或站内绝对路径） */
  img?: string
  /** 跳转链接（可选，仅允许 http(s) 或站内绝对路径） */
  link?: string
  /** 卡片标题 */
  name: string
  /** 卡片描述（可选） */
  desc?: string
  /** 作者名称（可选） */
  author?: string
  /** 作者头像地址（可选，仅允许 http(s) 或站内绝对路径） */
  avatar?: string
}

/**
 * 去除单行 YAML 值后的注释部分（`#` 前需为空白且不在引号内）。
 *
 * @param line 原始行文本
 * @returns 去除注释后的行文本
 */
function stripYamlComment(line: string): string {
  let quote: string | null = null
  for (let i = 0; i < line.length; i += 1) {
    const ch = line[i]!
    if (quote) {
      if (ch === '\\' && quote === '"') {
        i += 1
        continue
      }
      if (ch === quote) quote = null
      continue
    }
    if (ch === "'" || ch === '"') {
      quote = ch
      continue
    }
    if (ch === '#' && (i === 0 || /\s/.test(line[i - 1]!))) {
      return line.slice(0, i)
    }
  }
  return line
}

/**
 * 去掉 YAML 标量值的包裹引号并还原常见转义。
 *
 * @param value 原始值文本
 * @returns 去引号后的值
 */
function unquoteYamlValue(value: string): string {
  const text = value.trim()
  if (text.length >= 2) {
    const first = text[0]
    const last = text[text.length - 1]
    if (first === '"' && last === '"') {
      return text.slice(1, -1).replace(/\\"/g, '"').replace(/\\\\/g, '\\')
    }
    if (first === "'" && last === "'") {
      return text.slice(1, -1).replace(/''/g, "'")
    }
  }
  return text
}

/**
 * 解析 `key: value` 形式的单行 YAML 片段并写入当前卡片项的原始字段集合。
 *
 * @param text 单行文本
 * @param target 当前卡片项的原始字段集合
 */
function assignYamlKeyValue(text: string, target: Record<string, string>): void {
  const colon = text.indexOf(':')
  if (colon <= 0) return
  const key = text.slice(0, colon).trim().toLowerCase()
  const value = unquoteYamlValue(text.slice(colon + 1))
  if (!key || !value) return
  target[key] = value
}

/**
 * 将 YAML 列表文本逐项解析为原始字段集合数组。
 *
 * @param source 容器内提取出的 YAML 文本
 * @param maxItems 最大解析项数
 * @returns 原始字段集合数组
 */
function parseYamlItemRecords(source: string, maxItems: number): Record<string, string>[] {
  const records: Record<string, string>[] = []
  let current: Record<string, string> | null = null

  /**
   * 提交当前正在解析的列表项。
   */
  const commit = (): void => {
    if (!current) return
    if (Object.keys(current).length > 0) records.push(current)
    current = null
  }

  for (const rawLine of source.replace(/\r\n?/g, '\n').split('\n')) {
    const line = stripYamlComment(rawLine)
    if (!line.trim()) continue
    // 跳过容器内 YAML 代码块的围栏标记行
    if (/^\s*(?:`{3,}|~{3,})/.test(line)) continue
    const itemMatch = line.match(/^\s*-(?:\s+(.*))?$/)
    if (itemMatch) {
      commit()
      current = {}
      const rest = (itemMatch[1] ?? '').trim()
      if (rest) assignYamlKeyValue(rest, current)
      continue
    }
    if (current) assignYamlKeyValue(line.trim(), current)
  }
  commit()
  return records.slice(0, maxItems)
}

/**
 * 解析 cardList 容器内的 YAML 列表文本为卡片项数组。
 *
 * @param source 容器内提取出的 YAML 文本
 * @returns 解析后的卡片项数组（最多 200 项）
 */
function parseCardListYaml(source: string): CardListItem[] {
  const items: CardListItem[] = []
  for (const record of parseYamlItemRecords(source, 200)) {
    const name = (record.name ?? '').trim()
    const desc = (record.desc ?? '').trim()
    if (!name && !desc) continue
    items.push({
      name,
      desc,
      avatar: record.avatar,
      link: record.link,
      bgColor: record.bgcolor,
      textColor: record.textcolor,
    })
  }
  return items
}

/**
 * 解析 cardImgList 容器内的 YAML 列表文本为图文卡片项数组。
 *
 * @param source 容器内提取出的 YAML 文本
 * @returns 解析后的图文卡片项数组（最多 200 项）
 */
function parseCardImgListYaml(source: string): CardImgListItem[] {
  const items: CardImgListItem[] = []
  for (const record of parseYamlItemRecords(source, 200)) {
    const name = (record.name ?? '').trim()
    const desc = (record.desc ?? '').trim()
    if (!name && !desc) continue
    items.push({
      img: record.img,
      link: record.link,
      name,
      desc: desc || undefined,
      author: (record.author ?? '').trim() || undefined,
      avatar: record.avatar,
    })
  }
  return items
}

/**
 * 校验并归一化卡片链接或头像地址，仅放行 http(s) 与站内绝对路径。
 *
 * @param value 原始地址
 * @returns 合法地址，非法或为空时返回 undefined
 */
function normalizeCardUrl(value: string | undefined): string | undefined {
  if (!value) return undefined
  const url = value.trim()
  if (/^https?:\/\/[^\s]+$/i.test(url)) return url
  if (/^\/(?!\/)[^\s]*$/.test(url)) return url
  return undefined
}

/**
 * 校验并归一化卡片颜色值，避免任意 CSS 注入。
 *
 * @param value 原始颜色文本
 * @returns 合法颜色值，非法或为空时返回 undefined
 */
function normalizeCardColor(value: string | undefined): string | undefined {
  if (!value) return undefined
  const color = value.trim()
  if (/^#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{4}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$/.test(color)) return color
  if (/^(?:rgb|rgba|hsl|hsla)\(\s*[-0-9.%,\s/]+\)$/i.test(color)) return color
  if (/^var\(--[a-zA-Z0-9-]+\)$/.test(color)) return color
  if (/^[a-zA-Z]{3,20}$/.test(color)) return color
  return undefined
}

/**
 * 根据十六进制背景色估算合适的对比文字色，用于未显式指定 textColor 的场景。
 *
 * @param bgColor 背景色值
 * @returns 深色或浅色文字色，非十六进制色时返回 undefined
 */
function pickContrastTextColor(bgColor: string): string | undefined {
  const match = bgColor.trim().match(/^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$/)
  if (!match) return undefined
  let raw = match[1]!
  if (raw.length === 3) {
    raw = raw
      .split('')
      .map((ch) => ch + ch)
      .join('')
  }
  const r = parseInt(raw.slice(0, 2), 16)
  const g = parseInt(raw.slice(2, 4), 16)
  const b = parseInt(raw.slice(4, 6), 16)
  const luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255
  return luminance > 0.62 ? '#0f172a' : '#f8fafc'
}

/**
 * 渲染普通卡片列表 HTML 片段。
 *
 * @param items 卡片项数组
 * @param lineAttr 源码行号属性串
 * @returns 卡片网格 HTML 字符串
 */
function renderCardList(items: CardListItem[], lineAttr: string): string {
  if (items.length === 0) {
    return (
      `<div class="zg-card-list zg-card-list-empty"${lineAttr}>` +
      `<p class="zg-card-empty">卡片列表暂无有效内容，请检查容器内的 YAML 配置。</p>` +
      `</div>`
    )
  }
  const cards = items
    .map((item) => {
      const name = escapeHtml(item.name)
      const desc = escapeHtml(item.desc)
      const avatar = normalizeCardUrl(item.avatar)
      const link = normalizeCardUrl(item.link)
      const bgColor = normalizeCardColor(item.bgColor)
      const textColor = normalizeCardColor(item.textColor) ?? (bgColor ? pickContrastTextColor(bgColor) : undefined)
      const styleParts: string[] = []
      if (bgColor) styleParts.push(`background-color:${bgColor}`)
      if (textColor) styleParts.push(`color:${textColor}`)
      const styleAttr = styleParts.length ? ` style="${escapeHtml(styleParts.join(';'))}"` : ''
      const className = bgColor ? 'zg-card zg-card-custom-bg' : 'zg-card'
      const inner =
        (avatar ? `<img class="zg-card-avatar" src="${escapeHtml(avatar)}" alt="" loading="lazy" />` : '') +
        `<div class="zg-card-main">` +
        (name ? `<p class="zg-card-name">${name}</p>` : '') +
        (desc ? `<p class="zg-card-desc">${desc}</p>` : '') +
        `</div>`
      if (link) {
        const targetAttr = /^https?:\/\//i.test(link) ? ' target="_blank" rel="noopener noreferrer"' : ''
        return `<a class="${className}" href="${escapeHtml(link)}"${targetAttr}${styleAttr}>${inner}</a>`
      }
      return `<div class="${className}"${styleAttr}>${inner}</div>`
    })
    .join('')
  return `<div class="zg-card-list"${lineAttr}>${cards}</div>`
}

/**
 * 渲染图文卡片列表 HTML 片段。
 *
 * @param items 图文卡片项数组
 * @param lineAttr 源码行号属性串
 * @returns 图文卡片网格 HTML 字符串
 */
function renderCardImgList(items: CardImgListItem[], lineAttr: string): string {
  if (items.length === 0) {
    return (
      `<div class="zg-img-card-list zg-card-list-empty"${lineAttr}>` +
      `<p class="zg-card-empty">图文卡片列表暂无有效内容，请检查容器内的 YAML 配置。</p>` +
      `</div>`
    )
  }
  const cards = items
    .map((item) => {
      const name = escapeHtml(item.name)
      const desc = escapeHtml(item.desc ?? '')
      const author = escapeHtml(item.author ?? '')
      const img = normalizeCardUrl(item.img)
      const link = normalizeCardUrl(item.link)
      const avatar = normalizeCardUrl(item.avatar)
      const coverHtml = img
        ? `<div class="zg-img-card-cover-wrap"><img class="zg-img-card-cover" src="${escapeHtml(img)}" alt="${name}" loading="lazy" /></div>`
        : ''
      const footerHtml =
        author || avatar
          ? `<div class="zg-img-card-footer">` +
            (avatar ? `<img class="zg-img-card-avatar" src="${escapeHtml(avatar)}" alt="" loading="lazy" />` : '') +
            (author ? `<span class="zg-img-card-author">${author}</span>` : '') +
            `</div>`
          : ''
      const inner =
        coverHtml +
        `<div class="zg-img-card-body">` +
        (name ? `<p class="zg-img-card-name">${name}</p>` : '') +
        (desc ? `<p class="zg-img-card-desc">${desc}</p>` : '') +
        footerHtml +
        `</div>`
      if (link) {
        const targetAttr = /^https?:\/\//i.test(link) ? ' target="_blank" rel="noopener noreferrer"' : ''
        return `<a class="zg-img-card" href="${escapeHtml(link)}"${targetAttr}>${inner}</a>`
      }
      return `<div class="zg-img-card">${inner}</div>`
    })
    .join('')
  return `<div class="zg-img-card-list"${lineAttr}>${cards}</div>`
}

/**
 * 注册卡片列表容器（`::: cardList` 普通卡片列表、`::: cardImgList` 图文卡片列表，均使用内部 YAML 代码块）。
 * 容器内 YAML 在核心规则阶段转换为卡片项并替换为单个 `zg_card_list` / `zg_card_img_list` token。
 *
 * @param md markdown-it 实例
 */
function cardListPlugin(md: MarkdownItInstance): void {
  containerPlugin(md, 'cardList', {
    validate(params: string) {
      return params.trim() === 'cardList'
    },
    render() {
      return ''
    },
  })
  containerPlugin(md, 'cardImgList', {
    validate(params: string) {
      return params.trim() === 'cardImgList'
    },
    render() {
      return ''
    },
  })

  md.core.ruler.after('block', 'zg_card_list', (state) => {
    const tokens = state.tokens
    for (let i = 0; i < tokens.length; i += 1) {
      const open = tokens[i]!
      const isImgList = open.type === 'container_cardImgList_open'
      if (open.type !== 'container_cardList_open' && !isImgList) continue
      const openType = open.type
      const closeType = isImgList ? 'container_cardImgList_close' : 'container_cardList_close'
      let depth = 1
      let closeIndex = -1
      let yamlSource = ''
      for (let j = i + 1; j < tokens.length; j += 1) {
        const cur = tokens[j]!
        if (cur.type === openType) {
          depth += 1
        } else if (cur.type === closeType) {
          depth -= 1
          if (depth === 0) {
            closeIndex = j
            break
          }
        } else if (cur.type === 'fence' && !yamlSource) {
          yamlSource = cur.content
        }
      }
      if (closeIndex < 0) continue
      if (!yamlSource && open.map && tokens[closeIndex]!.map) {
        // 兼容未使用 ```yaml 代码块包裹、直接书写 YAML 的写法
        const lines = state.src.split('\n')
        yamlSource = lines.slice(open.map[0] + 1, tokens[closeIndex]!.map![0]).join('\n')
      }
      const sourceLine = open.map ? open.map[0] + 1 : undefined
      const cardToken = new state.Token(isImgList ? 'zg_card_img_list' : 'zg_card_list', '', 0)
      cardToken.block = true
      cardToken.map = open.map
      cardToken.meta = isImgList
        ? { items: parseCardImgListYaml(yamlSource), sourceLine }
        : { items: parseCardListYaml(yamlSource), sourceLine }
      tokens.splice(i, closeIndex - i + 1, cardToken)
    }
    return true
  })

  md.renderer.rules.zg_card_list = (tokens, idx) => {
    const token = tokens[idx]!
    const meta = token.meta as { items?: CardListItem[]; sourceLine?: number } | null
    const lineAttr = meta?.sourceLine ? ` data-line="${meta.sourceLine}"` : ''
    return renderCardList(meta?.items ?? [], lineAttr)
  }
  md.renderer.rules.zg_card_img_list = (tokens, idx) => {
    const token = tokens[idx]!
    const meta = token.meta as { items?: CardImgListItem[]; sourceLine?: number } | null
    const lineAttr = meta?.sourceLine ? ` data-line="${meta.sourceLine}"` : ''
    return renderCardImgList(meta?.items ?? [], lineAttr)
  }
}

/**
 * 为顶层块元素注入源码行号 `data-line`（从 1 开始），并生成 H2-H4 锚点与 TOC。
 *
 * @param md markdown-it 实例
 */
function lineAndHeadingPlugin(md: MarkdownItInstance): void {
  const trackedOpenTypes = new Set([
    'heading_open',
    'paragraph_open',
    'blockquote_open',
    'bullet_list_open',
    'ordered_list_open',
    'table_open',
    'hr',
  ])

  md.core.ruler.push('zg_line_and_toc', (state) => {
    const env = state.env as Partial<ZhigeRenderEnv>
    if (!env.toc) env.toc = []
    if (!env.slugCounts) env.slugCounts = new Map<string, number>()

    const tokens = state.tokens
    let containerDepth = 0
    for (let i = 0; i < tokens.length; i += 1) {
      const token = tokens[i]!
      if (token.type.startsWith('container_')) {
        if (token.type.endsWith('_open')) containerDepth += 1
        else if (token.type.endsWith('_close')) containerDepth = Math.max(0, containerDepth - 1)
      }
      if (token.level === 0 && trackedOpenTypes.has(token.type) && token.map) {
        token.attrSet('data-line', String(token.map[0] + 1))
      }

      if (token.type === 'heading_open') {
        if (containerDepth > 0) {
          // 历史笔记常在容器内用 <h2> 作为强调句：降级为容器内标题段落，不生成锚点与 TOC
          token.tag = 'p'
          token.attrJoin('class', 'zg-callout-heading')
          const closeToken = tokens[i + 2]
          if (closeToken && closeToken.type === 'heading_close') {
            closeToken.tag = 'p'
          }
          continue
        }
      }

      if (token.type === 'heading_open' && (token.tag === 'h2' || token.tag === 'h3' || token.tag === 'h4')) {
        const inlineToken = tokens[i + 1]
        if (!inlineToken || inlineToken.type !== 'inline') continue
        const headingText = (inlineToken.children ?? [])
          .filter((child) => child.type === 'text' || child.type === 'code_inline')
          .map((child) => child.content)
          .join('')
          .trim()

        if (!headingText) continue
        const level = Number.parseInt(token.tag.slice(1), 10)
        const id = slugifyHeading(headingText, env.slugCounts)
        token.attrSet('id', id)
        env.toc.push({ id, title: headingText, level })

        const anchor = new state.Token('html_inline', '', 0)
        anchor.content = `<a class="zg-heading-anchor header-anchor" href="#${escapeHtml(id)}" aria-label="锚点链接">#</a>`
        inlineToken.children?.unshift(anchor)
      }
    }
  })
}

/**
 * 放行历史笔记兼容预处理产出的白名单内联 HTML（带颜色 `<span>`、`<mark>`、`<video>`）。
 * 其余原始 HTML 仍由 `html: false` 转义为纯文本，并最终经 DOMPurify 清洗。
 */
const SAFE_LEGACY_INLINE_RE = /^(?:<span style="color:(?:#[0-9a-fA-F]{3,6}|[a-zA-Z]{3,20})">|<\/span>|<mark>|<\/mark>|<video controls src="(?:https?:\/\/|\/)[^"\s<>]+"><\/video>)/

/**
 * 注册历史笔记兼容内联白名单放行插件，仅放行安全颜色 `<span>`、`<mark>` 与 `<video>`。
 *
 * @param md markdown-it 实例
 */
function legacySafeHtmlPlugin(md: MarkdownItInstance): void {
  md.inline.ruler.before('html_inline', 'zg_legacy_safe_html', (state, silent) => {
    if (state.src.charCodeAt(state.pos) !== 0x3c) return false
    const rest = state.src.slice(state.pos, state.posMax)
    const match = rest.match(SAFE_LEGACY_INLINE_RE)
    if (!match) return false
    if (!silent) {
      const token = state.push('html_inline', '', 0)
      token.content = match[0]
    }
    state.pos += match[0].length
    return true
  })
}

/**
 * 构建并配置知阁全站唯一的 markdown-it 渲染器实例。
 *
 * @returns 已挂载所有插件与安全规则的 markdown-it 实例
 */
function createRenderer(): MarkdownItInstance {
  const md = new MarkdownIt({
    html: false,
    // 保持历史笔记的单换行即换行约定：段落内单换行即换行
    breaks: true,
    linkify: true,
    typographer: false,
  })

  md.use(codeGroupPlugin)
  md.use(calloutContainersPlugin)
  md.use(layoutContainersPlugin)
  md.use(cardListPlugin)
  md.use(mathPlugin)
  md.use(taskListPlugin)
  md.use(legacySafeHtmlPlugin)
  md.use(lineAndHeadingPlugin)

  // 统一代码块渲染（含标题、行高亮、Shiki 双主题与 Mermaid 占位）
  md.renderer.rules.fence = (tokens, idx) => {
    const token = tokens[idx]!
    const meta = parseFenceMeta(token.info)
    const sourceLine = token.map ? token.map[0] + 1 : undefined
    return renderCodeCardHtml(token.content, meta, sourceLine)
  }

  md.renderer.rules.code_block = (tokens, idx) => {
    const token = tokens[idx]!
    const sourceLine = token.map ? token.map[0] + 1 : undefined
    return renderCodeCardHtml(
      token.content,
      { lang: 'text', label: 'text', highlightLines: new Set() },
      sourceLine,
    )
  }

  // 表格外包滚动容器
  md.renderer.rules.table_open = (tokens, idx, options, _env, self) => {
    const token = tokens[idx]!
    const lineVal = token.attrGet('data-line')
    const lineAttr = lineVal !== null ? ` data-line="${escapeHtml(String(lineVal))}"` : ''
    if (token.attrs) {
      token.attrs = token.attrs.filter(([name]) => name !== 'data-line')
    }
    return `<div class="table-wrap"${lineAttr}>${self.renderToken(tokens, idx, options)}`
  }
  md.renderer.rules.table_close = (tokens, idx, options, _env, self) =>
    `${self.renderToken(tokens, idx, options)}</div>`

  // 外链安全加固
  const defaultLinkOpen =
    md.renderer.rules.link_open ??
    ((tokens, idx, options, _env, self) => self.renderToken(tokens, idx, options))

  md.renderer.rules.link_open = (tokens, idx, options, env, self) => {
    const token = tokens[idx]!
    const href = String(token.attrGet('href') ?? '')
    if (/^https?:\/\//i.test(href)) {
      token.attrSet('target', '_blank')
      token.attrSet('rel', 'noopener noreferrer')
    }
    return defaultLinkOpen(tokens, idx, options, env, self)
  }

  // 图片默认懒加载
  const defaultImage =
    md.renderer.rules.image ??
    ((tokens, idx, options, _env, self) => self.renderToken(tokens, idx, options))

  md.renderer.rules.image = (tokens, idx, options, env, self) => {
    const token = tokens[idx]!
    token.attrSet('loading', 'lazy')
    return defaultImage(tokens, idx, options, env, self)
  }

  return md
}

/** 全站复用的单例 Markdown 渲染器实例 */
const markdownRenderer = createRenderer()

/**
 * 知阁全站唯一 Markdown 渲染管线（编辑器实时预览与知识库阅读端 100% 共用）。
 * 保持 `html: false`，并经 DOMPurify 严格白名单清洗后返回安全 HTML 与 H2-H4 大纲。
 *
 * @param source 原始 Markdown 源码字符串
 * @returns 包含安全 HTML 字符串与 H2-H4 大纲项数组的渲染结果
 */
export function renderMarkdown(source: string): RenderMarkdownResult {
  ensurePurifyHook()
  const env: ZhigeRenderEnv = {
    toc: [],
    slugCounts: new Map<string, number>(),
  }
  const rawHtml = markdownRenderer.render(preprocessLegacyMarkdown(source ?? ''), env)
  const cleanHtml = DOMPurify.sanitize(rawHtml, PURIFY_CONFIG) as string
  return {
    html: cleanHtml,
    toc: env.toc,
  }
}
