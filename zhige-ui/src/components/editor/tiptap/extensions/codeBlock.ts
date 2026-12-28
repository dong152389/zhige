/**
 * 知阁增强代码块节点。
 * 继承自 `@tiptap/extension-code-block`，额外支持 `[文件名]` 标签与 `{1,3-5}` 高亮行语法双向无损往返，
 * 排除 `mermaid`（交由 `ZhigeMermaid` 原子节点接管），并支持 Tab 缩进 2 空格与 Cmd/Ctrl+Enter 跳出代码块。
 */
import CodeBlock, { type CodeBlockOptions } from '@tiptap/extension-code-block'
import { Selection } from '@tiptap/pm/state'
import type { NodeViewRenderer } from '@tiptap/core'
import {
  computeSafeFenceLength,
  findFencedCodeStart,
  formatFenceInfo,
  parseFenceMeta,
  scanFencedCodeBlock,
} from './containerTokenizer'

/** 增强代码块配置项 */
export interface ZhigeCodeBlockOptions extends CodeBlockOptions {
  /** 可选自定义 NodeView 渲染器（仅浏览器编辑态注入） */
  nodeView: NodeViewRenderer | null
}

/**
 * 判断围栏代码块元信息是否属于普通增强代码块（排除 Mermaid）。
 *
 * @param lang 标准化语言标识
 * @returns 非 `mermaid` 时返回 `true`
 */
function isNonMermaidFence(lang: string): boolean {
  return lang !== 'mermaid'
}

/**
 * 知阁增强代码块扩展定义。
 */
export const ZhigeCodeBlock = CodeBlock.extend<ZhigeCodeBlockOptions>({
  priority: 120,

  addOptions() {
    return {
      ...this.parent?.(),
      languageClassPrefix: 'language-',
      exitOnTripleEnter: true,
      exitOnArrowDown: true,
      exitOnArrowUp: true,
      defaultLanguage: null,
      enableTabIndentation: true,
      tabSize: 2,
      HTMLAttributes: {},
      nodeView: null,
    }
  },

  addAttributes() {
    return {
      ...this.parent?.(),
      label: {
        default: '',
        parseHTML: (el: HTMLElement) => el.getAttribute('data-label') ?? '',
        renderHTML: (attrs: Record<string, unknown>) =>
          attrs.label ? { 'data-label': String(attrs.label) } : {},
      },
      highlightLines: {
        default: '',
        parseHTML: (el: HTMLElement) => el.getAttribute('data-highlight-lines') ?? '',
        renderHTML: (attrs: Record<string, unknown>) =>
          attrs.highlightLines ? { 'data-highlight-lines': String(attrs.highlightLines) } : {},
      },
    }
  },

  addNodeView() {
    return this.options.nodeView ?? null
  },

  addKeyboardShortcuts() {
    return {
      ...this.parent?.(),
      'Mod-Enter': ({ editor }) => {
        const { state } = editor
        const { $from } = state.selection
        if ($from.parent.type !== this.type) return false
        const afterPos = $from.after()
        if (afterPos === undefined) return false
        const paragraphType = state.schema.nodes.paragraph
        if (!paragraphType) return false
        return editor
          .chain()
          .command(({ tr, dispatch }) => {
            if (!dispatch) return true
            const paragraph = paragraphType.create()
            tr.insert(afterPos, paragraph)
            tr.setSelection(Selection.near(tr.doc.resolve(afterPos + 1)))
            tr.scrollIntoView()
            return true
          })
          .focus()
          .run()
      },
    }
  },

  // 复用标准 code token 名称，确保 4 空格缩进代码块与自定义围栏代码块都能被正确解析
  markdownTokenName: 'code',

  markdownTokenizer: {
    name: 'zgCodeFence',
    level: 'block',
    start(src: string): number {
      return findFencedCodeStart(src, (meta) => isNonMermaidFence(meta.lang))
    },
    tokenize(src: string) {
      const scanned = scanFencedCodeBlock(src, (meta) => isNonMermaidFence(meta.lang))
      if (!scanned) return undefined
      return {
        type: 'code',
        raw: scanned.raw,
        lang: scanned.meta.lang,
        label: scanned.meta.label,
        highlightLines: scanned.meta.highlightLines,
        text: scanned.code,
      }
    },
  },

  parseMarkdown(token, helpers) {
    const rawInfo = String(token.lang ?? '')
    const parsedMeta =
      typeof token.label === 'string' || typeof token.highlightLines === 'string'
        ? {
            lang: rawInfo.trim().toLowerCase(),
            label: String(token.label ?? ''),
            highlightLines: String(token.highlightLines ?? ''),
          }
        : parseFenceMeta(rawInfo)

    // 兜底保护：若意外落入 mermaid token，交回其他解析器处理
    if (parsedMeta.lang === 'mermaid') return []

    const text = typeof token.text === 'string' ? token.text : ''
    return helpers.createNode(
      'codeBlock',
      {
        language: parsedMeta.lang || null,
        label: parsedMeta.label,
        highlightLines: parsedMeta.highlightLines,
      },
      text ? [helpers.createTextNode(text)] : [],
    )
  },

  renderMarkdown(node) {
    const attrs = node.attrs ?? {}
    const info = formatFenceInfo(
      attrs.language ? String(attrs.language) : '',
      attrs.label ? String(attrs.label) : '',
      attrs.highlightLines ? String(attrs.highlightLines) : '',
    )
    const code = (node.content ?? []).map((child) => child.text ?? '').join('')
    const fence = '`'.repeat(computeSafeFenceLength(code))
    return code ? `${fence}${info}\n${code}\n${fence}` : `${fence}${info}\n\n${fence}`
  },
})
