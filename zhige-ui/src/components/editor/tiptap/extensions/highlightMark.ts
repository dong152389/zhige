/**
 * 知阁行内高亮标记扩展（`<mark>...</mark>`）。
 * 支持 HTML 解析/渲染与自定义 Markdown 词法器，兼容浏览器与纯 Node 环境下双向无损往返。
 */
import { Mark, type NodeViewRenderer } from '@tiptap/core'

declare module '@tiptap/core' {
  interface Commands<ReturnType> {
    highlight: {
      /** 应用 `<mark>` 行内高亮 */
      setHighlight: () => ReturnType
      /** 切换 `<mark>` 行内高亮 */
      toggleHighlight: () => ReturnType
      /** 取消 `<mark>` 行内高亮 */
      unsetHighlight: () => ReturnType
    }
  }
}

/** 高亮标记扩展配置项 */
export interface HighlightMarkOptions {
  /** 预留自定义视图（当前仅使用原生 `<mark>` 标签） */
  nodeView?: NodeViewRenderer | null
}

/**
 * 创建 `<mark>` 行内高亮标记扩展。
 */
export const HighlightMark = Mark.create<HighlightMarkOptions>({
  name: 'highlight',

  parseHTML() {
    return [{ tag: 'mark' }]
  },

  renderHTML() {
    return ['mark', 0]
  },

  addCommands() {
    return {
      setHighlight:
        () =>
        ({ commands }) =>
          commands.setMark(this.name),
      toggleHighlight:
        () =>
        ({ commands }) =>
          commands.toggleMark(this.name),
      unsetHighlight:
        () =>
        ({ commands }) =>
          commands.unsetMark(this.name),
    }
  },

  markdownTokenName: 'zgHighlight',

  markdownTokenizer: {
    name: 'zgHighlight',
    level: 'inline',
    start(src: string): number {
      return src.search(/<mark>/i)
    },
    tokenize(src: string, _tokens, lexer) {
      const match = src.match(/^<mark>([\s\S]+?)<\/mark>/i)
      if (!match) return undefined
      const inner = match[1] ?? ''
      return {
        type: 'zgHighlight',
        raw: match[0],
        text: inner,
        tokens: lexer.inlineTokens(inner),
      }
    },
  },

  parseMarkdown(token, helpers) {
    return helpers.applyMark('highlight', helpers.parseInline(token.tokens ?? []))
  },

  renderMarkdown(node, helpers) {
    return `<mark>${helpers.renderChildren(node)}</mark>`
  },
})
