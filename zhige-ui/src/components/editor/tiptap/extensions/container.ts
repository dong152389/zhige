/**
 * 知阁定理容器（`::: theorem 标题`）与对齐布局容器（`::: left/center/right/justify`）扩展。
 * 复用统一嵌套容器扫描器，支持定理内部嵌套 `::: right` 署名块等组合场景。
 */
import { Node, mergeAttributes, type NodeViewRenderer } from '@tiptap/core'
import type { AlignDirection } from '../constants'
import {
  findContainerStart,
  scanContainerBlock,
  stripWrappingQuotes,
} from './containerTokenizer'

/** 对齐容器支持的合法方向集合 */
const ALIGN_SET = new Set<string>(['left', 'center', 'right', 'justify'])

/** 通用容器节点配置项 */
export interface ContainerNodeOptions {
  /** 可选自定义 NodeView 渲染器（仅浏览器编辑态注入） */
  nodeView: NodeViewRenderer | null
}

/**
 * 校验参数是否为定理容器 `::: theorem [标题]`。
 *
 * @param params 容器首行冒号后的参数文本
 * @returns 命中定理容器时返回 `true`
 */
function isTheoremParams(params: string): boolean {
  return /^theorem(?:\s+.*)?$/.test(params.trim())
}

/**
 * 校验参数是否为精确对齐容器 `::: left / center / right / justify`。
 *
 * @param params 容器首行冒号后的参数文本
 * @returns 命中对齐容器时返回 `true`
 */
function isAlignParams(params: string): boolean {
  return ALIGN_SET.has(params.trim())
}

/**
 * 知阁定理容器节点定义（`::: theorem 标题`）。
 */
export const ZhigeTheorem = Node.create<ContainerNodeOptions>({
  name: 'zhigeTheorem',
  priority: 93,
  group: 'block',
  content: 'block+',
  defining: true,

  addOptions() {
    return {
      nodeView: null,
    }
  },

  addAttributes() {
    return {
      title: {
        default: '定理',
        parseHTML: (el: HTMLElement) => el.getAttribute('data-title') ?? '定理',
        renderHTML: (attrs: Record<string, unknown>) => ({
          'data-title': String(attrs.title ?? ''),
        }),
      },
    }
  },

  parseHTML() {
    return [{ tag: 'div[data-zg-theorem]' }]
  },

  renderHTML({ HTMLAttributes }) {
    return [
      'div',
      mergeAttributes({ 'data-zg-theorem': 'true', class: 'zg-theorem custom-block theorem' }, HTMLAttributes),
      0,
    ]
  },

  addNodeView() {
    return this.options.nodeView ?? null
  },

  markdownTokenName: 'zgTheorem',

  markdownTokenizer: {
    name: 'zgTheorem',
    level: 'block',
    start(src: string): number {
      return findContainerStart(src, isTheoremParams)
    },
    tokenize(src: string, _tokens, lexer) {
      const scanned = scanContainerBlock(src, isTheoremParams)
      if (!scanned) return undefined
      const match = scanned.params.match(/^theorem(?:\s+([\s\S]*))?$/)
      const title = stripWrappingQuotes((match?.[1] ?? '').trim())
      const tokens = scanned.body.trim() ? lexer.blockTokens(scanned.body) : []
      return {
        type: 'zgTheorem',
        raw: scanned.raw,
        title,
        tokens,
      }
    },
  },

  parseMarkdown(token, helpers) {
    const children = helpers.parseChildren(token.tokens ?? [])
    return helpers.createNode(
      'zhigeTheorem',
      {
        title: String(token.title ?? ''),
      },
      children.length > 0 ? children : [helpers.createNode('paragraph', undefined, [])],
    )
  },

  renderMarkdown(node, helpers) {
    const title = String(node.attrs?.title ?? '').trim()
    const header = title ? `::: theorem ${title}` : '::: theorem'
    const inner = helpers.renderChildren(node.content ?? [], '\n\n').trim()
    return inner ? `${header}\n${inner}\n:::` : `${header}\n\n:::`
  },
})

/**
 * 知阁对齐布局容器节点定义（`::: left / center / right / justify`）。
 */
export const ZhigeAlign = Node.create<ContainerNodeOptions>({
  name: 'zhigeAlign',
  priority: 92,
  group: 'block',
  content: 'block+',
  defining: true,

  addOptions() {
    return {
      nodeView: null,
    }
  },

  addAttributes() {
    return {
      align: {
        default: 'center' as AlignDirection,
        parseHTML: (el: HTMLElement) => {
          const val = el.getAttribute('data-align') ?? 'center'
          return ALIGN_SET.has(val) ? val : 'center'
        },
        renderHTML: (attrs: Record<string, unknown>) => ({
          'data-align': String(attrs.align ?? 'center'),
        }),
      },
    }
  },

  parseHTML() {
    return [{ tag: 'div[data-zg-align]' }]
  },

  renderHTML({ node, HTMLAttributes }) {
    const align = String(node.attrs.align ?? 'center')
    return [
      'div',
      mergeAttributes({ 'data-zg-align': 'true', class: `zg-layout zg-layout-${align}` }, HTMLAttributes),
      0,
    ]
  },

  addNodeView() {
    return this.options.nodeView ?? null
  },

  markdownTokenName: 'zgAlign',

  markdownTokenizer: {
    name: 'zgAlign',
    level: 'block',
    start(src: string): number {
      return findContainerStart(src, isAlignParams)
    },
    tokenize(src: string, _tokens, lexer) {
      const scanned = scanContainerBlock(src, isAlignParams)
      if (!scanned) return undefined
      const align = scanned.params.trim() as AlignDirection
      const tokens = scanned.body.trim() ? lexer.blockTokens(scanned.body) : []
      return {
        type: 'zgAlign',
        raw: scanned.raw,
        align,
        tokens,
      }
    },
  },

  parseMarkdown(token, helpers) {
    const rawAlign = String(token.align ?? 'center')
    const align: AlignDirection = ALIGN_SET.has(rawAlign) ? (rawAlign as AlignDirection) : 'center'
    const children = helpers.parseChildren(token.tokens ?? [])
    return helpers.createNode(
      'zhigeAlign',
      { align },
      children.length > 0 ? children : [helpers.createNode('paragraph', undefined, [])],
    )
  },

  renderMarkdown(node, helpers) {
    const rawAlign = String(node.attrs?.align ?? 'center')
    const align: AlignDirection = ALIGN_SET.has(rawAlign) ? (rawAlign as AlignDirection) : 'center'
    const inner = helpers.renderChildren(node.content ?? [], '\n\n').trim()
    return inner ? `::: ${align}\n${inner}\n:::` : `::: ${align}\n\n:::`
  },
})
