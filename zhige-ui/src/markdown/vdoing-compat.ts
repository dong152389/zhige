/**
 * VuePress vdoing 主题与 Typora 导出语法的兼容预处理。
 *
 * 知阁的笔记由 VuePress vdoing 笔记库迁移而来，正文中存在大量 vdoing / Typora 独有写法：
 * - vdoing 自定义容器：`::: note` / `::: tip` / `::: warning` / `::: danger` / `::: details`
 * - Typora 导出的原始 HTML：`<figure>`、`<figcaption>`、`<img>`、`<font color>`、`<span class="orange">`、
 *   `<span style="font-weight:bold">`、`<mark>`、`<table>`、`<ul>/<ol>`、`<blockquote>`、`<video>`、`<br>` 等
 * - VuePress 永久链接站内跳转：`/pages/xxxxxx/`
 *
 * 本模块在 markdown-it 解析前把上述写法归一化为知阁渲染管线可安全渲染的 Markdown，
 * 以及极少量白名单内联 HTML（带颜色的 `<span>`、`<mark>`、`<video>`），
 * 由 renderer.ts 中的白名单内联规则放行、DOMPurify 最终清洗，`html: false` 保持不变。
 */

interface NormalizeContext {
  htmlTokens: string[]
  codeSpans: string[]
}

interface FenceSegment {
  type: 'code' | 'text'
  content: string
}

const NAMED_COLORS = new Set([
  'red', 'blue', 'green', 'orange', 'gray', 'grey', 'purple', 'brown', 'teal', 'navy',
  'maroon', 'olive', 'black', 'white', 'crimson', 'gold', 'darkred', 'darkblue', 'darkgreen',
  'magenta', 'cyan', 'yellow', 'pink', 'silver', 'lime', 'aqua', 'fuchsia', 'indigo', 'violet',
])

const SAFE_COLOR_RE = /^(?:#?[0-9a-f]{3}|#?[0-9a-f]{6})$/

const HTML_COMMENT_RE = /<!--[\s\S]*?-->/g
const STYLE_BLOCK_RE = /<style\b[^>]*>[\s\S]*?<\/style>/gi

function decodeAttr(value: string): string {
  return value
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&amp;/g, '&')
}

function getAttr(attrs: string, name: string): string | null {
  const re = new RegExp(`\\b${name}\\s*=\\s*"([^"]*)"|\\b${name}\\s*=\\s*'([^']*)'`, 'i')
  const match = attrs.match(re)
  if (!match) return null
  return decodeAttr(match[1] ?? match[2] ?? '')
}

/** 归一化颜色值：仅放行命名色与 3/6 位十六进制色值，其余丢弃 */
function normalizeColor(raw: string | null): string | null {
  if (!raw) return null
  const value = raw.trim().toLowerCase()
  if (SAFE_COLOR_RE.test(value)) {
    return value.startsWith('#') ? value : `#${value}`
  }
  return NAMED_COLORS.has(value) ? value : null
}

function escapeDestination(url: string): string {
  return /[\s()]/.test(url) ? `<${url}>` : url
}

function emitHtml(ctx: NormalizeContext, html: string): string {
  ctx.htmlTokens.push(html)
  return `\u0000HT${ctx.htmlTokens.length - 1}\u0000`
}

/** 仅转换白名单内的行内 HTML，并剥离其余表现型标签（保留未知标签为普通文本） */
function inlineConvert(text: string, ctx: NormalizeContext): string {
  let r = text

  r = r.replace(/<a\b([^>]*)>([\s\S]*?)<\/a\s*>/gi, (_m, attrs: string, inner: string) => {
    const href = getAttr(attrs, 'href')
    const label = inlineConvert(inner, ctx).trim()
    if (!href) return label
    return `[${label}](${escapeDestination(href)})`
  })

  r = r.replace(/<code\b[^>]*>([\s\S]*?)<\/code\s*>/gi, (_m, inner: string) => {
    const content = inner.replace(/`/g, "'").trim()
    return content ? `\`${content}\`` : ''
  })

  r = r.replace(/<(strong|b)\b[^>]*>([\s\S]*?)<\/\1\s*>/gi, (_m, _tag: string, inner: string) => `**${inlineConvert(inner, ctx)}**`)
  r = r.replace(/<(em|i)\b[^>]*>([\s\S]*?)<\/\1\s*>/gi, (_m, _tag: string, inner: string) => `*${inlineConvert(inner, ctx)}*`)

  r = r.replace(/<mark\b[^>]*>([\s\S]*?)<\/mark\s*>/gi, (_m, inner: string) =>
    emitHtml(ctx, `<mark>${inlineConvert(inner, ctx)}</mark>`),
  )

  r = r.replace(/<span\b([^>]*)>([\s\S]*?)<\/span\s*>/gi, (_m, attrs: string, inner: string) => {
    const converted = inlineConvert(inner, ctx)
    const style = getAttr(attrs, 'style') ?? ''
    const cls = getAttr(attrs, 'class') ?? ''
    if (/font-weight\s*:\s*bold/i.test(style)) {
      return `**${converted}**`
    }
    let color = normalizeColor(getAttr(attrs, 'color'))
    if (!color && /(?:^|\s)orange(?:\s|$)/i.test(cls)) {
      color = '#e6a23c'
    }
    if (!color) {
      const styleColor = style.match(/(?:^|;)\s*color\s*:\s*([^;]+)/i)
      if (styleColor?.[1]) color = normalizeColor(styleColor[1])
    }
    return color ? emitHtml(ctx, `<span style="color:${color}">${converted}</span>`) : converted
  })

  r = r.replace(/<font\b([^>]*)>([\s\S]*?)<\/font\s*>/gi, (_m, attrs: string, inner: string) => {
    const converted = inlineConvert(inner, ctx)
    const color = normalizeColor(getAttr(attrs, 'color'))
    return color ? emitHtml(ctx, `<span style="color:${color}">${converted}</span>`) : converted
  })

  r = r.replace(/<img\b[^>]*\/?>/gi, (tag: string) => {
    const src = getAttr(tag, 'src')
    if (!src) return ''
    const alt = getAttr(tag, 'alt') ?? ''
    return `![${alt}](${escapeDestination(src)})`
  })

  r = r.replace(/<br\s*\/?>/gi, ' ')

  // 剥离残留的表现型标签（含未闭合标签），未知标签保持为普通文本由 markdown-it 转义展示
  r = r.replace(/<\/?(?:font|span|mark|strong|b|em|i|code)\b[^>]*>/gi, '')

  return r
}

function findMatchingClose(text: string, startIdx: number, tag: string): number {
  const re = new RegExp(`<\\/?${tag}\\b[^>]*>`, 'gi')
  re.lastIndex = startIdx
  let depth = 0
  let match: RegExpExecArray | null
  while ((match = re.exec(text)) !== null) {
    if (match[0].startsWith('</')) {
      depth -= 1
      if (depth === 0) return match.index + match[0].length
    } else {
      depth += 1
    }
  }
  return -1
}

function convertListBlock(blockHtml: string, indent: string, ctx: NormalizeContext): string {
  const open = blockHtml.match(/^<(ul|ol)\b[^>]*>/i)
  if (!open) return inlineConvert(blockHtml, ctx)
  const tag = (open[1] ?? 'ul').toLowerCase()
  const closeIdx = findMatchingClose(blockHtml, 0, tag)
  const inner = blockHtml.slice(open[0].length, closeIdx >= 0 ? blockHtml.lastIndexOf(`</${tag}`) : blockHtml.length)

  const items: string[] = []
  const liOpenRe = /<li\b[^>]*>/gi
  let cursor = 0
  while (cursor < inner.length) {
    liOpenRe.lastIndex = cursor
    const openMatch = liOpenRe.exec(inner)
    if (!openMatch) break
    const closePos = findMatchingClose(inner, openMatch.index, 'li')
    if (closePos < 0) break
    const bodyEnd = inner.lastIndexOf('</li', closePos)
    items.push(inner.slice(openMatch.index + openMatch[0].length, bodyEnd))
    cursor = closePos
  }

  const lines: string[] = []
  let counter = 0
  for (const rawItem of items) {
    counter += 1
    let textPart = rawItem
    const nestedBlocks: string[] = []
    let searchFrom = 0
    while (true) {
      const nested = rawItem.slice(searchFrom).match(/<(ul|ol)\b[^>]*>/i)
      if (!nested) break
      const start = searchFrom + (nested.index ?? 0)
      const nestedTag = (nested[1] ?? 'ul').toLowerCase()
      const end = findMatchingClose(rawItem, start, nestedTag)
      if (end < 0) break
      if (textPart === rawItem) textPart = rawItem.slice(0, start)
      nestedBlocks.push(rawItem.slice(start, end))
      searchFrom = end
    }
    const text = inlineConvert(textPart, ctx).replace(/\s+/g, ' ').trim()
    const marker = tag === 'ol' ? `${counter}.` : '-'
    lines.push(`${indent}${marker} ${text}`.replace(/\s+$/, ''))
    for (const nested of nestedBlocks) {
      lines.push(convertListBlock(nested, indent + '    ', ctx))
    }
  }
  return lines.join('\n')
}

function convertHtmlLists(text: string, ctx: NormalizeContext): string {
  let s = text
  for (let guard = 0; guard < 60; guard += 1) {
    const match = s.match(/<(ul|ol)\b[^>]*>/i)
    if (!match || match.index === undefined) break
    const tag = (match[1] ?? 'ul').toLowerCase()
    const start = match.index
    const end = findMatchingClose(s, start, tag)
    if (end < 0) break
    const block = s.slice(start, end)
    const converted = convertListBlock(block, '', ctx)
    const before = s.slice(0, start)
    const after = s.slice(end)
    const prefix = before.replace(/[ \t]*$/, '')
    const separatorBefore = prefix === '' || prefix.endsWith('\n\n') ? '' : '\n\n'
    const separatorAfter = after === '' || after.startsWith('\n\n') ? '' : '\n\n'
    s = `${prefix}${separatorBefore}${converted}${separatorAfter}${after.replace(/^\n+/, '')}`
  }
  return s
}

function htmlTableToMarkdown(tableHtml: string, ctx: NormalizeContext): string {
  let title = ''
  const caption = tableHtml.match(/<caption\b[^>]*>([\s\S]*?)<\/caption>/i)
  if (caption?.[1]) {
    title = inlineConvert(caption[1], ctx).replace(/<[^>]+>/g, '').replace(/\s+/g, ' ').trim()
  }
  const rows: { cells: string[]; allTh: boolean }[] = []
  const rowRe = /<tr\b[^>]*>([\s\S]*?)<\/tr>/gi
  let rowMatch: RegExpExecArray | null
  while ((rowMatch = rowRe.exec(tableHtml)) !== null) {
    const cells: string[] = []
    let allTh = true
    const cellRe = /<(t[hd])\b[^>]*>([\s\S]*?)<\/\1\s*>/gi
    let cellMatch: RegExpExecArray | null
    while ((cellMatch = cellRe.exec(rowMatch[1] ?? '')) !== null) {
      if ((cellMatch[1] ?? '').toLowerCase() !== 'th') allTh = false
      const inner = (cellMatch[2] ?? '').replace(/<br\s*\/?>/gi, ' / ')
      let text = inlineConvert(inner, ctx)
      text = text.replace(/<[^>]+>/g, '')
      text = text.replace(/\s*\n\s*/g, ' ').replace(/\s+/g, ' ').trim()
      text = text.split('|').join('\\|')
      cells.push(text)
    }
    if (cells.length) rows.push({ cells, allTh })
  }
  if (!rows.length) return ''
  const maxCols = Math.max(...rows.map((row) => row.cells.length))
  const pad = (cells: string[]): string[] => {
    const copy = cells.slice()
    while (copy.length < maxCols) copy.push('')
    return copy
  }
  let header: string[]
  let body: { cells: string[]; allTh: boolean }[]
  const first = rows[0]!
  if (first.cells.length >= maxCols) {
    header = first.cells
    body = rows.slice(1)
  } else if (first.allTh) {
    if (!title) title = first.cells.join(' ')
    const second = rows[1]
    if (second && second.cells.length >= maxCols) {
      header = second.cells
      body = rows.slice(2)
    } else {
      header = pad(first.cells)
      body = rows.slice(1)
    }
  } else {
    header = pad(first.cells)
    body = rows.slice(1)
  }
  const out: string[] = []
  if (title) out.push(title, '')
  out.push(`| ${header.join(' | ')} |`)
  out.push(`| ${header.map(() => '---').join(' | ')} |`)
  for (const row of body) {
    out.push(`| ${pad(row.cells).join(' | ')} |`)
  }
  return out.join('\n')
}

function normalizeText(text: string, ctx: NormalizeContext): string {
  let s = text.replace(/`[^`\n]+`/g, (span) => {
    ctx.codeSpans.push(span)
    return `\u0000IC${ctx.codeSpans.length - 1}\u0000`
  })

  s = s.replace(HTML_COMMENT_RE, '')
  s = s.replace(STYLE_BLOCK_RE, '')

  // <figure> -> Markdown 图片 + 图注
  s = s.replace(/<figure\b[^>]*>([\s\S]*?)<\/figure>/gi, (_m, inner: string) => {
    const imgMatch = inner.match(/<img\b[^>]*>/i)
    const capMatch = inner.match(/<figcaption\b[^>]*>([\s\S]*?)<\/figcaption>/i)
    const caption = capMatch?.[1]
      ? inlineConvert(capMatch[1], ctx).replace(/<[^>]+>/g, '').replace(/\s+/g, ' ').trim()
      : ''
    let img = ''
    if (imgMatch) {
      const src = getAttr(imgMatch[0], 'src')
      const alt = getAttr(imgMatch[0], 'alt') || caption
      if (src) img = `![${alt}](${escapeDestination(src)})`
    }
    if (!img) return caption ? `\n\n${caption}\n\n` : ''
    return `\n\n${img}\n\n${caption ? `${caption}\n\n` : ''}`
  })

  // <video> -> 白名单内联视频标签
  s = s.replace(/<video\b[^>]*\bsrc\s*=\s*"([^"]+)"[^>]*>(?:<\/video>)?/gi, (_m, src: string) => {
    const url = decodeAttr(src).trim()
    if (!/^(?:https?:\/\/|\/)[^"\s<>]+$/.test(url)) return ''
    return `\n\n${emitHtml(ctx, `<video controls src="${url}"></video>`)}\n\n`
  })

  // 原始 HTML 表格 -> Markdown 表格（跳过 vdoing 复制插件损坏的 xxxxxxxxxx 行）
  s = s.replace(/<table\b[^>]*>[\s\S]*?<\/table>/gi, (match: string, offset: number, whole: string) => {
    const lineStart = whole.lastIndexOf('\n', offset) + 1
    if (whole.slice(lineStart, offset).startsWith('xxxxxxxxxx')) return match
    const converted = htmlTableToMarkdown(match, ctx)
    return converted ? `\n\n${converted}\n\n` : ''
  })

  // <blockquote> -> Markdown 引用
  s = s.replace(/<blockquote\b[^>]*>([\s\S]*?)<\/blockquote>/gi, (_m, inner: string) => {
    const body = inlineConvert(inner.replace(/<\/?p\b[^>]*>/gi, '\n\n'), ctx)
    const lines = body.split('\n').map((line) => line.trim()).filter((line) => line.length > 0)
    return `\n\n${lines.map((line) => `> ${line}`).join('\n>\n')}\n\n`
  })

  // <br> 处理（Markdown 表格行内转为分隔符，行尾丢弃，行中转为硬换行）
  s = s.split('\n').map((line) => {
    if (!/<br\s*\/?>/i.test(line)) return line
    if (/^\s*\|.*\|\s*$/.test(line)) {
      return line.replace(/<br\s*\/?>/gi, ' / ')
    }
    if (/^\s*<br\s*\/?>\s*$/i.test(line)) return ''
    let out = line.replace(/<br\s*\/?>\s*$/i, '')
    out = out.replace(/<br\s*\/?>/gi, '  \n')
    return out
  }).join('\n')

  // HTML 列表 -> Markdown 列表
  s = convertHtmlLists(s, ctx)

  // HTML 标题 -> Markdown 标题
  s = s.replace(/<h([1-6])\b[^>]*>([\s\S]*?)<\/h\1\s*>/gi, (_m, level: string, inner: string) => {
    const title = inlineConvert(inner, ctx).replace(/<[^>]+>/g, '').trim()
    return `\n\n${'#'.repeat(Number(level))} ${title}\n\n`
  })

  // <p> / <div> 剥离标签保留内容
  s = s.replace(/<\/?p\b[^>]*>/gi, '\n\n')
  s = s.replace(/<\/?div\b[^>]*>/gi, '\n')

  // vdoing 容器别名：::: notes -> ::: note（由 renderer 原生支持）
  s = s.replace(/^ {0,3}:::[ \t]*notes?(?=[ \t]*$|[ \t]+)/gm, '::: note')

  // VuePress 永久链接站内跳转 -> 知阁文档路由
  s = s.replace(/\/pages\/([0-9a-z]{6})\/?/g, '/notes/$1')

  // 行内 HTML 归一化
  s = inlineConvert(s, ctx)

  // 原始 <a> 转换后可能产生的 /pages/ 链接
  s = s.replace(/\/pages\/([0-9a-z]{6})\/?/g, '/notes/$1')
  s = s.replace(/\(<\/notes\/([^>\s)]+)>\)/g, '(/notes/$1)')

  return s
}

function splitFences(markdown: string): FenceSegment[] {
  const lines = markdown.split('\n')
  const segments: FenceSegment[] = []
  let textBuf: string[] = []
  let codeBuf: string[] = []
  let fence: { char: string; len: number } | null = null

  for (const line of lines) {
    if (!fence) {
      const open = line.match(/^ {0,3}(`{3,}|~{3,})(.*)$/)
      if (open && !(open[1]![0] === '`' && (open[2] ?? '').includes('`'))) {
        if (textBuf.length) {
          segments.push({ type: 'text', content: textBuf.join('\n') })
          textBuf = []
        }
        fence = { char: open[1]![0] ?? '`', len: open[1]!.length }
        codeBuf = [line]
        continue
      }
      textBuf.push(line)
    } else {
      codeBuf.push(line)
      const close = line.match(/^ {0,3}(`{3,}|~{3,})[ \t]*$/)
      if (close && close[1]![0] === fence.char && close[1]!.length >= fence.len) {
        segments.push({ type: 'code', content: codeBuf.join('\n') })
        codeBuf = []
        fence = null
      }
    }
  }
  if (fence) {
    segments.push({ type: 'code', content: codeBuf.join('\n') })
  } else if (textBuf.length) {
    segments.push({ type: 'text', content: textBuf.join('\n') })
  }
  return segments
}

function restorePlaceholders(text: string, ctx: NormalizeContext): string {
  let out = text
  for (let pass = 0; pass < 6; pass += 1) {
    const next = out
      .replace(/\u0000HT(\d+)\u0000/g, (_m, idx: string) => ctx.htmlTokens[Number(idx)] ?? '')
      .replace(/\u0000IC(\d+)\u0000/g, (_m, idx: string) => ctx.codeSpans[Number(idx)] ?? '')
    if (next === out) break
    out = next
  }
  return out
}

/** 对 vdoing / Typora 语法做兼容预处理，输出可被知阁渲染管线安全解析的 Markdown */
export function preprocessVdoingMarkdown(source: string): string {
  if (!source) return ''
  const normalized = source.replace(/\r\n/g, '\n').replace(/\r/g, '\n')
  const ctx: NormalizeContext = { htmlTokens: [], codeSpans: [] }
  const segments = splitFences(normalized)
  const parts = segments.map((segment) => (segment.type === 'code' ? segment.content : normalizeText(segment.content, ctx)))
  let out = restorePlaceholders(parts.join('\n'), ctx)
  out = out.replace(/\n{3,}/g, '\n\n')
  return out
}
