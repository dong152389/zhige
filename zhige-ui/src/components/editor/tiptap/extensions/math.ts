/**
 * 知阁 KaTeX 数学公式扩展（块级 `$$...$$` 与行内 `$...$`）。
 * 行内公式与 `src/markdown/renderer.ts` 保持一致的货币防误匹配规则，避免将 `$100` 等金额识别为公式。
 */
import { Node, mergeAttributes, type NodeViewRenderer } from '@tiptap/core'

/** 数学公式节点配置项 */
export interface MathNodeOptions {
  /** 可选自定义 NodeView 渲染器（仅浏览器编辑态注入） */
  nodeView: NodeViewRenderer | null
}

/**
 * 判断字符码是否为空格或制表符。
 *
 * @param code Unicode 字符码
 * @returns 为空格或制表符时返回 `true`
 */
function isInlineSpace(code: number): boolean {
  return code === 0x20 || code === 0x09
}

/**
 * 在 `src` 起始位置扫描行内 `$...$` 数学公式，避免误匹配货币符号（如 `$100 和 $200`）。
 *
 * @param src 待扫描的 Markdown 行内文本切片
 * @returns 匹配成功返回原文与公式表达式，否则返回 `null`
 */
function scanInlineMath(src: string): { raw: string; latex: string } | null {
  if (src.charCodeAt(0) !== 0x24 /* $ */) return null
  if (src.charCodeAt(1) === 0x24 /* $$ */) return null
  if (src.length < 3) return null

  const firstCode = src.charCodeAt(1)
  if (isInlineSpace(firstCode) || firstCode === 0x0a || firstCode === 0x0d) return null

  let pos = 1
  while ((pos = src.indexOf('$', pos)) !== -1) {
    // 禁止跨行匹配，避免段落中两个无关金额符号跨行闭合
    const segment = src.slice(1, pos)
    if (segment.includes('\n')) return null

    // 跳过反斜杠转义的 \$
    let backslashes = 0
    let scan = pos - 1
    while (scan >= 1 && src.charCodeAt(scan) === 0x5c /* \ */) {
      backslashes += 1
      scan -= 1
    }
    if (backslashes % 2 === 1) {
      pos += 1
      continue
    }

    const prevCode = src.charCodeAt(pos - 1)
    const nextCode = pos + 1 < src.length ? src.charCodeAt(pos + 1) : -1
    if (isInlineSpace(prevCode) || (nextCode >= 0x30 && nextCode <= 0x39)) {
      // 遇到未转义且不符合闭合规则的 `$`（如金额 `$50或$60`），直接终止本次匹配以免吞掉后续真正的公式
      return null
    }

    if (!segment.trim()) return null
    return {
      raw: src.slice(0, pos + 1),
      latex: segment,
    }
  }

  return null
}

/**
 * 在 `src` 中定位首个可能触发行内公式的 `$` 下标（跳过 `$$` 与紧随空白的 `$`）。
 *
 * @param src 行内文本
 * @returns 候选索引；未找到返回 `-1`
 */
function findInlineMathStart(src: string): number {
  let idx = 0
  while ((idx = src.indexOf('$', idx)) !== -1) {
    if (src.charCodeAt(idx + 1) === 0x24) {
      idx += 2
      continue
    }
    const next = src.charCodeAt(idx + 1)
    if (Number.isNaN(next) || isInlineSpace(next) || next === 0x0a || next === 0x0d) {
      idx += 1
      continue
    }
    return idx
  }
  return -1
}

/**
 * 块级 KaTeX 数学公式原子节点（`$$...$$`）。
 */
export const ZhigeMathBlock = Node.create<MathNodeOptions>({
  name: 'zhigeMathBlock',
  priority: 96,
  group: 'block',
  atom: true,
  selectable: true,
  draggable: true,

  addOptions() {
    return {
      nodeView: null,
    }
  },

  addAttributes() {
    return {
      latex: {
        default: '',
        parseHTML: (el: HTMLElement) => el.getAttribute('data-latex') ?? '',
        renderHTML: (attrs: Record<string, unknown>) => ({
          'data-latex': String(attrs.latex ?? ''),
        }),
      },
    }
  },

  parseHTML() {
    return [{ tag: 'div[data-zg-math-block]' }]
  },

  renderHTML({ HTMLAttributes }) {
    return ['div', mergeAttributes({ 'data-zg-math-block': 'true', class: 'zg-math-block' }, HTMLAttributes)]
  },

  addNodeView() {
    return this.options.nodeView ?? null
  },

  markdownTokenName: 'zgMathBlock',

  markdownTokenizer: {
    name: 'zgMathBlock',
    level: 'block',
    start(src: string): number {
      const match = src.match(/^ {0,3}\$\$/m)
      return match?.index ?? -1
    },
    tokenize(src: string) {
      const firstLineMatch = src.match(/^ {0,3}\$\$([^\r\n]*)(?:\r?\n|$)/)
      if (!firstLineMatch) return undefined

      const rest = (firstLineMatch[1] ?? '').trim()
      // 单行块公式：$$ E = mc^2 $$
      if (rest.length >= 2 && rest.endsWith('$$')) {
        const latex = rest.slice(0, -2).trim()
        return {
          type: 'zgMathBlock',
          raw: firstLineMatch[0],
          latex,
        }
      }

      const afterFirstLine = firstLineMatch[0].length
      const lines = src.slice(afterFirstLine).split('\n')
      let consumed = afterFirstLine
      const bodyLines: string[] = []
      if (rest) bodyLines.push(rest)

      let closed = false
      for (const rawLine of lines) {
        const lineLen = rawLine.length + (consumed + rawLine.length < src.length ? 1 : 0)
        consumed += lineLen
        const cleanLine = rawLine.endsWith('\r') ? rawLine.slice(0, -1) : rawLine
        const trimmed = cleanLine.trim()
        if (trimmed === '$$' || trimmed.endsWith('$$')) {
          if (trimmed !== '$$') {
            bodyLines.push(trimmed.slice(0, -2).trimEnd())
          }
          closed = true
          break
        }
        bodyLines.push(cleanLine)
      }

      if (!closed) return undefined

      return {
        type: 'zgMathBlock',
        raw: src.slice(0, consumed),
        latex: bodyLines.join('\n').trim(),
      }
    },
  },

  parseMarkdown(token, helpers) {
    return helpers.createNode('zhigeMathBlock', {
      latex: String(token.latex ?? ''),
    })
  },

  renderMarkdown(node) {
    const latex = String(node.attrs?.latex ?? '').trim()
    return latex ? `$$\n${latex}\n$$` : '$$\n\n$$'
  },
})

/**
 * 行内 KaTeX 数学公式原子节点（`$...$`）。
 */
export const ZhigeMathInline = Node.create<MathNodeOptions>({
  name: 'zhigeMathInline',
  priority: 96,
  group: 'inline',
  inline: true,
  atom: true,
  selectable: true,

  addOptions() {
    return {
      nodeView: null,
    }
  },

  addAttributes() {
    return {
      latex: {
        default: '',
        parseHTML: (el: HTMLElement) => el.getAttribute('data-latex') ?? '',
        renderHTML: (attrs: Record<string, unknown>) => ({
          'data-latex': String(attrs.latex ?? ''),
        }),
      },
    }
  },

  parseHTML() {
    return [{ tag: 'span[data-zg-math-inline]' }]
  },

  renderHTML({ HTMLAttributes }) {
    return ['span', mergeAttributes({ 'data-zg-math-inline': 'true' }, HTMLAttributes)]
  },

  addNodeView() {
    return this.options.nodeView ?? null
  },

  markdownTokenName: 'zgMathInline',

  markdownTokenizer: {
    name: 'zgMathInline',
    level: 'inline',
    start(src: string): number {
      return findInlineMathStart(src)
    },
    tokenize(src: string) {
      const scanned = scanInlineMath(src)
      if (!scanned) return undefined
      return {
        type: 'zgMathInline',
        raw: scanned.raw,
        latex: scanned.latex,
      }
    },
  },

  parseMarkdown(token, helpers) {
    return helpers.createNode('zhigeMathInline', {
      latex: String(token.latex ?? ''),
    })
  },

  renderMarkdown(node) {
    const latex = String(node.attrs?.latex ?? '').trim()
    return `$${latex}$`
  },
})
