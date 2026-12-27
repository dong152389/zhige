import MarkdownIt, {
  type Env,
  type MarkdownIt as MarkdownItInstance,
  type Token,
} from 'markdown-it'
import markdownItContainer from 'markdown-it-container'
import katex from 'katex'
import 'katex/dist/katex.min.css'
import DOMPurify, { type Config as DOMPurifyConfig } from 'dompurify'
import type { TocItem } from '@/types/doc'
import { highlightCodeToLines, shikiReadyVersion } from '@/markdown/shiki'
import { preprocessVdoingMarkdown } from '@/markdown/vdoing-compat'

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

/** 自定义提示容器类型与默认中文标题映射 */
const CALLOUT_LABELS: Record<string, string> = {
  tip: '提示',
  info: '说明',
  note: '笔记',
  warning: '注意',
  danger: '警告',
  details: '详情',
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
 * 注册 VuePress / vdoing 风格自定义容器：`tip` / `info` / `note` / `warning` / `danger` / `details`。
 *
 * @param md markdown-it 实例
 */
function calloutContainersPlugin(md: MarkdownItInstance): void {
  const types = ['tip', 'info', 'note', 'warning', 'danger', 'details'] as const
  const containerPlugin = markdownItContainer as unknown as (
    instance: MarkdownItInstance,
    name: string,
    opts: {
      validate: (params: string) => boolean
      render: (tokens: Token[], idx: number) => string
    },
  ) => void

  for (const type of types) {
    md.use(containerPlugin, type, {
      validate(params: string) {
        return new RegExp(`^${type}(?:\\s+(.*))?$`).test(params.trim())
      },
      render(tokens: Token[], idx: number) {
        const token = tokens[idx]!
        if (token.nesting === 1) {
          const match = token.info.trim().match(new RegExp(`^${type}(?:\\s+(.*))?$`))
          const customTitle = match?.[1]?.trim() ?? ''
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
          // vdoing 笔记常在容器内用 <h2> 作为强调句：降级为容器内标题段落，不生成锚点与 TOC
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
 * 放行 vdoing 兼容预处理产出的白名单内联 HTML（带颜色 `<span>`、`<mark>`、`<video>`）。
 * 其余原始 HTML 仍由 `html: false` 转义为纯文本，并最终经 DOMPurify 清洗。
 */
const SAFE_VDOING_INLINE_RE = /^(?:<span style="color:(?:#[0-9a-fA-F]{3,6}|[a-zA-Z]{3,20})">|<\/span>|<mark>|<\/mark>|<video controls src="(?:https?:\/\/|\/)[^"\s<>]+"><\/video>)/

/**
 * 注册 vdoing 兼容内联白名单放行插件，仅放行安全颜色 `<span>`、`<mark>` 与 `<video>`。
 *
 * @param md markdown-it 实例
 */
function vdoingSafeHtmlPlugin(md: MarkdownItInstance): void {
  md.inline.ruler.before('html_inline', 'zg_vdoing_safe_html', (state, silent) => {
    if (state.src.charCodeAt(state.pos) !== 0x3c) return false
    const rest = state.src.slice(state.pos, state.posMax)
    const match = rest.match(SAFE_VDOING_INLINE_RE)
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
    // 与 VuePress vdoing 的 markdown.breaks 保持一致：段落内单换行即换行
    breaks: true,
    linkify: true,
    typographer: false,
  })

  md.use(codeGroupPlugin)
  md.use(calloutContainersPlugin)
  md.use(mathPlugin)
  md.use(taskListPlugin)
  md.use(vdoingSafeHtmlPlugin)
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
  const rawHtml = markdownRenderer.render(preprocessVdoingMarkdown(source ?? ''), env)
  const cleanHtml = DOMPurify.sanitize(rawHtml, PURIFY_CONFIG) as string
  return {
    html: cleanHtml,
    toc: env.toc,
  }
}
