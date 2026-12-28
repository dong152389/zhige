/**
 * 知阁 Tiptap v3 扩展聚合工厂。
 * 同时提供：
 * - `createZhigeExtensions(options)`：供 `VisualMarkdownEditor` 使用的完整扩展列表；
 * - `createZhigeMarkdownManager()`：无 `.vue`/DOM 依赖的纯 Markdown 管理器，供 Node/TS 双向往返测试复用。
 */
import type { AnyExtension, NodeViewRenderer } from '@tiptap/core'
import StarterKit from '@tiptap/starter-kit'
import { Markdown, MarkdownManager } from '@tiptap/markdown'
import { Placeholder } from '@tiptap/extensions'
import { Table, TableCell, TableHeader, TableRow } from '@tiptap/extension-table'
import { TaskItem, TaskList } from '@tiptap/extension-list'
import Image from '@tiptap/extension-image'
import { ZhigeCallout } from './callout'
import { ZhigeCodeBlock } from './codeBlock'
import { ZhigeDetails } from './details'
import { ZhigeMermaid } from './mermaid'
import { ZhigeMathBlock, ZhigeMathInline } from './math'
import { ZhigeAlign, ZhigeTheorem } from './container'
import { ZhigeRawBlock } from './rawBlock'
import { HighlightMark } from './highlightMark'

/** 自定义节点 Vue NodeView 渲染器注入映射 */
export interface ZhigeNodeViewMap {
  callout?: NodeViewRenderer
  codeBlock?: NodeViewRenderer
  details?: NodeViewRenderer
  mermaid?: NodeViewRenderer
  mathBlock?: NodeViewRenderer
  mathInline?: NodeViewRenderer
  theorem?: NodeViewRenderer
  align?: NodeViewRenderer
  rawBlock?: NodeViewRenderer
}

/** 构建知阁 Tiptap 扩展集合时的可选参数 */
export interface CreateZhigeExtensionsOptions {
  /** 空编辑区占位文案 */
  placeholder?: string
  /** 是否挂载 Placeholder 扩展（纯 Node 管理器测试时可关闭） */
  includePlaceholder?: boolean
  /** 注入的自定义 Vue NodeView 映射 */
  nodeViews?: ZhigeNodeViewMap
}

/**
 * 构建知阁 Tiptap v3 完整扩展列表。
 * 优先级说明：marked 对自定义 tokenizer 使用 unshift 注册，因此较低 priority 的节点更先参与词法匹配；
 * `ZhigeMermaid`(90) 先于 `ZhigeCodeBlock`(120)，各类 `:::` 容器前缀互斥且独立匹配。
 *
 * @param options 扩展装配配置
 * @returns 可直接传入 `new Editor({ extensions })` 或 `MarkdownManager` 的扩展数组
 */
export function createZhigeExtensions(options: CreateZhigeExtensionsOptions = {}): AnyExtension[] {
  const {
    placeholder = '输入正文内容，或键入 / 插入标题、提示框、代码块、图表与公式…',
    includePlaceholder = true,
    nodeViews = {},
  } = options

  const extensions: AnyExtension[] = [
    StarterKit.configure({
      codeBlock: false,
      heading: { levels: [1, 2, 3, 4] },
      link: {
        openOnClick: false,
        autolink: true,
        HTMLAttributes: {
          rel: 'noopener noreferrer',
        },
      },
    }),
    Markdown.configure({
      indentation: { style: 'space', size: 2 },
      markedOptions: {
        gfm: true,
        breaks: false,
      },
    }),
    Table.configure({
      resizable: false,
      renderWrapper: true,
      HTMLAttributes: {
        class: 'zg-ve-table',
      },
    }),
    TableRow,
    TableHeader,
    TableCell,
    TaskList.configure({
      HTMLAttributes: {
        class: 'zg-task-list',
      },
    }),
    TaskItem.configure({
      nested: true,
      HTMLAttributes: {
        class: 'zg-task-item',
      },
    }),
    Image.configure({
      inline: false,
      allowBase64: false,
      HTMLAttributes: {
        loading: 'lazy',
      },
    }),
    HighlightMark,
    ZhigeMermaid.configure({ nodeView: nodeViews.mermaid ?? null }),
    ZhigeCodeBlock.configure({ nodeView: nodeViews.codeBlock ?? null }),
    ZhigeCallout.configure({ nodeView: nodeViews.callout ?? null }),
    ZhigeDetails.configure({ nodeView: nodeViews.details ?? null }),
    ZhigeTheorem.configure({ nodeView: nodeViews.theorem ?? null }),
    ZhigeAlign.configure({ nodeView: nodeViews.align ?? null }),
    ZhigeRawBlock.configure({ nodeView: nodeViews.rawBlock ?? null }),
    ZhigeMathBlock.configure({ nodeView: nodeViews.mathBlock ?? null }),
    ZhigeMathInline.configure({ nodeView: nodeViews.mathInline ?? null }),
  ]

  if (includePlaceholder) {
    extensions.push(
      Placeholder.configure({
        placeholder,
        emptyEditorClass: 'is-editor-empty',
        emptyNodeClass: 'is-empty',
      }),
    )
  }

  return extensions
}

/**
 * 创建纯 Markdown 双向解析/序列化管理器（不挂载 Vue NodeView 与 Placeholder，可直接用于 Node 往返测试）。
 *
 * @returns 已注册全部知阁自定义语法的 `MarkdownManager` 实例
 */
export function createZhigeMarkdownManager(): MarkdownManager {
  return new MarkdownManager({
    indentation: { style: 'space', size: 2 },
    markedOptions: {
      gfm: true,
      breaks: false,
    },
    extensions: createZhigeExtensions({
      includePlaceholder: false,
    }),
  })
}

export {
  ZhigeAlign,
  ZhigeCallout,
  ZhigeCodeBlock,
  ZhigeDetails,
  ZhigeMathBlock,
  ZhigeMathInline,
  ZhigeMermaid,
  ZhigeRawBlock,
  ZhigeTheorem,
  HighlightMark,
}
