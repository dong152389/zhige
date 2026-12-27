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

/** 预处理过程中的占位符上下文，用于保护行内代码与白名单 HTML 片段 */
interface NormalizeContext {
  htmlTokens: string[]
  codeSpans: string[]
}

/** 围栏代码块切分后的文本/代码片段 */
interface FenceSegment {
  type: 'code' | 'text'
  content: string
}

/** 兼容预处理允许透传的 CSS 命名颜色集合 */
const NAMED_COLORS = new Set([
  'red', 'blue', 'green', 'orange', 'gray', 'grey', 'purple', 'brown', 'teal', 'navy',
  'maroon', 'olive', 'black', 'white', 'crimson', 'gold', 'darkred', 'darkblue', 'darkgreen',
  'magenta', 'cyan', 'yellow', 'pink', 'silver', 'lime', 'aqua', 'fuchsia', 'indigo', 'violet',
])

/** 3 位或 6 位十六进制颜色正则 */
const SAFE_COLOR_RE = /^(?:#?[0-9a-f]{3}|#?[0-9a-f]{6})$/

/** HTML 注释匹配正则 */
const HTML_COMMENT_RE = /<!--[\s\S]*?-->/g
/** `<style>` 标签块匹配正则 */
const STYLE_BLOCK_RE = /<style\b[^>]*>[\s\S]*?<\/style>/gi

/**
 * 反转义 HTML 属性值中的常用实体。
 *
 * @param value 原始属性值字符串
 * @returns 解码后的属性值文本
 */
function decodeAttr(value: string): string {
  return value
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&amp;/g, '&')
}

/**
 * 从 HTML 标签属性串中提取指定属性的值（忽略属性名大小写）。
 *
 * @param attrs HTML 开始标签内部的属性字符串
 * @param name 目标属性名
 * @returns 解码后的属性值；不存在时返回 null
 */
function getAttr(attrs: string, name: string): string | null {
  const re = new RegExp(`\\b${name}\\s*=\\s*"([^"]*)"|\\b${name}\\s*=\\s*'([^']*)'`, 'i')
  const match = attrs.match(re)
  if (!match) return null
  return decodeAttr(match[1] ?? match[2] ?? '')
}

/**
 * 归一化颜色值：仅放行命名色与 3/6 位十六进制色值，其余丢弃。
 *
 * @param raw 原始颜色字符串
 * @returns 安全归一化后的颜色值；不合法时返回 null
 */
function normalizeColor(raw: string | null): string | null {
  if (!raw) return null
  const value = raw.trim().toLowerCase()
  if (SAFE_COLOR_RE.test(value)) {
    return value.startsWith('#') ? value : `#${value}`
  }
  return NAMED_COLORS.has(value) ? value : null
}

/**
 * 对包含空白或括号的 Markdown 链接目标地址添加尖括号包裹。
 *
 * @param url 原始链接地址
 * @returns 转义后的 Markdown 目标地址
 */
function escapeDestination(url: string): string {
  return /[\s()]/.test(url) ? `<${url}>` : url
}

/**
 * 暂存白名单内联 HTML 片段并返回唯一占位符，防止后续文本清洗破坏结构。
 *
 * @param ctx 当前预处理上下文
 * @param html 白名单 HTML 字符串
 * @returns 内部占位符标记字符串
 */
function emitHtml(ctx: NormalizeContext, html: string): string {
  ctx.htmlTokens.push(html)
  return `\u0000HT${ctx.htmlTokens.length - 1}\u0000`
}

/**
 * 仅转换白名单内的行内 HTML，并剥离其余表现型标签（保留未知标签为普通文本）。
 *
 * @param text 待处理的行内文本片段
 * @param ctx 当前预处理上下文
 * @returns 归一化后的 Markdown / 占位符文本
 */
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

/**
 * 查找指定 HTML 标签对应的闭合结束位置（支持同名嵌套计数）。
 *
 * @param text 完整 HTML 文本
 * @param startIdx 起始标签下标
 * @param tag 标签名称（如 `ul`、`ol`、`li`）
 * @returns 闭合标签之后的字符下标；未匹配到时返回 -1
 */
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

/**
 * 递归将单个 HTML `<ul>` / `<ol>` 列表块转换为缩进 Markdown 列表。
 *
 * @param blockHtml HTML 列表块源码
 * @param indent 当前层级缩进空白
 * @param ctx 当前预处理上下文
 * @returns 转换后的 Markdown 列表文本
 */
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

/**
 * 扫描并批量将文本中的 HTML 列表块替换为 Markdown 列表（含最大迭代保护）。
 *
 * @param text 待处理的 Markdown/HTML 混合文本
 * @param ctx 当前预处理上下文
 * @returns 替换后的文本
 */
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

/**
 * 将原始 HTML `<table>` 转换为 GFM Markdown 表格，自动兼容标题行与缺列补齐。
 *
 * @param tableHtml 原始 HTML 表格字符串
 * @param ctx 当前预处理上下文
 * @returns 转换后的 Markdown 表格；无有效行时返回空字符串
 */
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
  /**
   * 将单行单元格补齐到表格最大列数。
   *
   * @param cells 当前行单元格数组
   * @returns 补齐后的单元格新数组
   */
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

/**
 * 对非围栏代码正文段执行 vdoing / Typora 语法归一化，先保护行内代码避免误改写。
 *
 * @param text 非代码块正文文本
 * @param ctx 当前预处理上下文
 * @returns 归一化后的正文片段
 */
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

/**
 * 按围栏代码块边界切分 Markdown 原文，确保代码块内部内容不被预处理改写。
 *
 * @param markdown 已统一换行符的 Markdown 文本
 * @returns 按顺序排列的代码段与普通文本段数组
 */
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

/**
 * 将预处理阶段生成的白名单 HTML 与行内代码占位符还原为原始内容。
 *
 * @param text 含占位符的中间文本
 * @param ctx 当前预处理上下文
 * @returns 还原占位符后的最终文本
 */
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

/**
 * 对 vdoing / Typora 语法做兼容预处理，输出可被知阁渲染管线安全解析的 Markdown。
 *
 * @param source 原始 Markdown 文本
 * @returns 兼容预处理后的 Markdown 文本
 */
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
