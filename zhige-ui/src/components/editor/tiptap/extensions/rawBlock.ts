/**
 * 知阁复杂扩展块无损兜底节点（`::: code-group`、`::: cardList`、`::: cardImgList`）。
 * 以原子块原样保存容器原始 Markdown，可视化编辑态调用 `renderMarkdown` 实时预览，
 * 支持原地展开源码编辑并零损耗序列化回原始语法。
 */
import { Node, mergeAttributes, type NodeViewRenderer } from '@tiptap/core'
import type { RawBlockType } from '../constants'
import { findContainerStart, scanContainerBlock } from './containerTokenizer'

/** 复杂扩展块允许的容器名集合 */
const RAW_BLOCK_TYPES = new Set<string>(['code-group', 'cardList', 'cardImgList'])

/** 复杂扩展块扩展配置项 */
export interface RawBlockOptions {
  /** 可选自定义 NodeView 渲染器（仅浏览器编辑态注入） */
  nodeView: NodeViewRenderer | null
}

/**
 * 校验容器参数是否属于复杂扩展兜底块。
 *
 * @param params 容器首行冒号后的参数文本
 * @returns 命中 `code-group` / `cardList` / `cardImgList` 时返回 `true`
 */
function isRawBlockParams(params: string): boolean {
  return RAW_BLOCK_TYPES.has(params.trim())
}

/**
 * 复杂扩展兜底原子块节点定义。
 */
export const ZhigeRawBlock = Node.create<RawBlockOptions>({
  name: 'zhigeRawBlock',
  priority: 95,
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
      blockType: {
        default: 'code-group' as RawBlockType,
        parseHTML: (el: HTMLElement) => {
          const val = el.getAttribute('data-block-type') ?? 'code-group'
          return RAW_BLOCK_TYPES.has(val) ? val : 'code-group'
        },
        renderHTML: (attrs: Record<string, unknown>) => ({
          'data-block-type': String(attrs.blockType ?? 'code-group'),
        }),
      },
      rawMarkdown: {
        default: '',
        parseHTML: (el: HTMLElement) => el.getAttribute('data-raw-markdown') ?? '',
        renderHTML: (attrs: Record<string, unknown>) => ({
          'data-raw-markdown': String(attrs.rawMarkdown ?? ''),
        }),
      },
    }
  },

  parseHTML() {
    return [{ tag: 'div[data-zg-raw-block]' }]
  },

  renderHTML({ HTMLAttributes }) {
    return ['div', mergeAttributes({ 'data-zg-raw-block': 'true' }, HTMLAttributes)]
  },

  addNodeView() {
    return this.options.nodeView ?? null
  },

  markdownTokenName: 'zgRawBlock',

  markdownTokenizer: {
    name: 'zgRawBlock',
    level: 'block',
    start(src: string): number {
      return findContainerStart(src, isRawBlockParams)
    },
    tokenize(src: string) {
      const scanned = scanContainerBlock(src, isRawBlockParams)
      if (!scanned) return undefined
      const blockType = scanned.params.trim() as RawBlockType
      return {
        type: 'zgRawBlock',
        raw: scanned.raw,
        blockType,
        rawMarkdown: scanned.raw.replace(/\r?\n$/, ''),
      }
    },
  },

  parseMarkdown(token, helpers) {
    const rawBlockType = String(token.blockType ?? 'code-group')
    const blockType: RawBlockType = RAW_BLOCK_TYPES.has(rawBlockType)
      ? (rawBlockType as RawBlockType)
      : 'code-group'
    return helpers.createNode('zhigeRawBlock', {
      blockType,
      rawMarkdown: String(token.rawMarkdown ?? ''),
    })
  },

  renderMarkdown(node) {
    return String(node.attrs?.rawMarkdown ?? '').replace(/\r?\n$/, '')
  },
})
