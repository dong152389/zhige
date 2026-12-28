/**
 * 知阁折叠详情容器节点（`::: details 标题`）。
 * 支持原地编辑标题与内部富文本，折叠状态由编辑态 Vue NodeView 本地维护以避免无意义触发文档变更。
 */
import { Node, mergeAttributes, type NodeViewRenderer } from '@tiptap/core'
import {
  findContainerStart,
  scanContainerBlock,
  stripWrappingQuotes,
} from './containerTokenizer'

/** 折叠详情节点配置项 */
export interface DetailsNodeOptions {
  /** 可选自定义 NodeView 渲染器（仅浏览器编辑态注入） */
  nodeView: NodeViewRenderer | null
}

/**
 * 校验容器参数是否为 `::: details [标题]`。
 *
 * @param params 容器首行冒号后的参数文本
 * @returns 命中 details 容器时返回 `true`
 */
function isDetailsParams(params: string): boolean {
  return /^details(?:\s+.*)?$/.test(params.trim())
}

/**
 * 折叠详情容器节点定义。
 */
export const ZhigeDetails = Node.create<DetailsNodeOptions>({
  name: 'zhigeDetails',
  priority: 94,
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
        default: '详情',
        parseHTML: (el: HTMLElement) => el.getAttribute('data-title') ?? '详情',
        renderHTML: (attrs: Record<string, unknown>) => ({
          'data-title': String(attrs.title ?? ''),
        }),
      },
    }
  },

  parseHTML() {
    return [{ tag: 'details[data-zg-details]' }]
  },

  renderHTML({ HTMLAttributes }) {
    return [
      'details',
      mergeAttributes({ 'data-zg-details': 'true', class: 'zg-details custom-block details' }, HTMLAttributes),
      0,
    ]
  },

  addNodeView() {
    return this.options.nodeView ?? null
  },

  markdownTokenName: 'zgDetails',

  markdownTokenizer: {
    name: 'zgDetails',
    level: 'block',
    start(src: string): number {
      return findContainerStart(src, isDetailsParams)
    },
    tokenize(src: string, _tokens, lexer) {
      const scanned = scanContainerBlock(src, isDetailsParams)
      if (!scanned) return undefined
      const match = scanned.params.match(/^details(?:\s+([\s\S]*))?$/)
      const rawTitle = (match?.[1] ?? '').trim()
      const title = stripWrappingQuotes(rawTitle)
      const tokens = scanned.body.trim() ? lexer.blockTokens(scanned.body) : []
      return {
        type: 'zgDetails',
        raw: scanned.raw,
        title,
        tokens,
      }
    },
  },

  parseMarkdown(token, helpers) {
    const children = helpers.parseChildren(token.tokens ?? [])
    return helpers.createNode(
      'zhigeDetails',
      {
        title: String(token.title ?? ''),
      },
      children.length > 0 ? children : [helpers.createNode('paragraph', undefined, [])],
    )
  },

  renderMarkdown(node, helpers) {
    const title = String(node.attrs?.title ?? '').trim()
    const header = title ? `::: details ${title}` : '::: details'
    const inner = helpers.renderChildren(node.content ?? [], '\n\n').trim()
    return inner ? `${header}\n${inner}\n:::` : `${header}\n\n:::`
  },
})
