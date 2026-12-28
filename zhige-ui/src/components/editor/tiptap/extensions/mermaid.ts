/**
 * 知阁 Mermaid 图表原子块节点（`` ```mermaid ``）。
 * 优先级高于普通代码块（marked 采用 unshift 注册，因此较低 priority 的扩展更先执行），
 * 并且 `ZhigeCodeBlock` 显式排除 `mermaid`，确保双向解析与序列化零冲突。
 */
import { Node, mergeAttributes, type NodeViewRenderer } from '@tiptap/core'
import { MERMAID_TEMPLATES } from '../constants'
import {
  computeSafeFenceLength,
  findFencedCodeStart,
  scanFencedCodeBlock,
} from './containerTokenizer'

/** Mermaid 节点配置项 */
export interface MermaidNodeOptions {
  /** 可选自定义 NodeView 渲染器（仅浏览器编辑态注入） */
  nodeView: NodeViewRenderer | null
}

/** 默认插入的 Mermaid 示例代码 */
const DEFAULT_MERMAID_CODE = MERMAID_TEMPLATES[0]!.code

/**
 * Mermaid 图表原子块节点定义。
 */
export const ZhigeMermaid = Node.create<MermaidNodeOptions>({
  name: 'zhigeMermaid',
  priority: 90,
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
      code: {
        default: DEFAULT_MERMAID_CODE,
        parseHTML: (el: HTMLElement) => el.getAttribute('data-code') ?? '',
        renderHTML: (attrs: Record<string, unknown>) => ({
          'data-code': String(attrs.code ?? ''),
        }),
      },
    }
  },

  parseHTML() {
    return [{ tag: 'div[data-zg-mermaid]' }]
  },

  renderHTML({ HTMLAttributes }) {
    return ['div', mergeAttributes({ 'data-zg-mermaid': 'true', class: 'zg-mermaid' }, HTMLAttributes)]
  },

  addNodeView() {
    return this.options.nodeView ?? null
  },

  markdownTokenName: 'zgMermaid',

  markdownTokenizer: {
    name: 'zgMermaid',
    level: 'block',
    start(src: string): number {
      return findFencedCodeStart(src, (meta) => meta.lang === 'mermaid')
    },
    tokenize(src: string) {
      const scanned = scanFencedCodeBlock(src, (meta) => meta.lang === 'mermaid')
      if (!scanned) return undefined
      return {
        type: 'zgMermaid',
        raw: scanned.raw,
        code: scanned.code,
      }
    },
  },

  parseMarkdown(token, helpers) {
    return helpers.createNode('zhigeMermaid', {
      code: String(token.code ?? ''),
    })
  },

  renderMarkdown(node) {
    const code = String(node.attrs?.code ?? '').replace(/\r?\n$/, '')
    const fence = '`'.repeat(computeSafeFenceLength(code))
    return code ? `${fence}mermaid\n${code}\n${fence}` : `${fence}mermaid\n\n${fence}`
  },
})
