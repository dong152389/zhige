/**
 * 知阁 Tiptap v3 自定义 Vue NodeView 绑定工厂。
 * 将纯 schema 扩展与浏览器端 Vue NodeView 组件解耦，确保 `extensions/` 模块可在无 DOM 的 Node 环境中独立执行往返测试。
 */
import { VueNodeViewRenderer } from '@tiptap/vue-3'
import type { ZhigeNodeViewMap } from './extensions'
import CalloutNodeView from './views/CalloutNodeView.vue'
import CodeBlockNodeView from './views/CodeBlockNodeView.vue'
import DetailsNodeView from './views/DetailsNodeView.vue'
import MermaidNodeView from './views/MermaidNodeView.vue'
import MathBlockNodeView from './views/MathBlockNodeView.vue'
import MathInlineNodeView from './views/MathInlineNodeView.vue'
import TheoremNodeView from './views/TheoremNodeView.vue'
import AlignNodeView from './views/AlignNodeView.vue'
import RawBlockNodeView from './views/RawBlockNodeView.vue'

/**
 * 判断 DOM 事件是否源自标记了 `data-node-control` 的节点交互控件（输入框、按钮、弹窗等）。
 * 命中后阻止 ProseMirror 捕获，避免误触发编辑器快捷键或选区劫持。
 *
 * @param event 原生 DOM 事件
 * @returns 来自节点控件内部时返回 `true`
 */
function isNodeControlEvent(event: Event): boolean {
  const target = event.target
  if (!(target instanceof Element)) return false
  return Boolean(target.closest('[data-node-control]'))
}

/**
 * 创建全部知阁自定义节点的 Vue NodeView 渲染器映射表。
 *
 * @returns 供 `createZhigeExtensions({ nodeViews })` 注入的映射对象
 */
export function createZhigeNodeViews(): ZhigeNodeViewMap {
  return {
    callout: VueNodeViewRenderer(CalloutNodeView, {
      stopEvent: ({ event }) => isNodeControlEvent(event),
    }),
    codeBlock: VueNodeViewRenderer(CodeBlockNodeView, {
      stopEvent: ({ event }) => isNodeControlEvent(event),
    }),
    details: VueNodeViewRenderer(DetailsNodeView, {
      stopEvent: ({ event }) => isNodeControlEvent(event),
    }),
    theorem: VueNodeViewRenderer(TheoremNodeView, {
      stopEvent: ({ event }) => isNodeControlEvent(event),
    }),
    align: VueNodeViewRenderer(AlignNodeView, {
      stopEvent: ({ event }) => isNodeControlEvent(event),
    }),
    mermaid: VueNodeViewRenderer(MermaidNodeView, {
      stopEvent: ({ event }) => isNodeControlEvent(event),
      ignoreMutation: () => true,
    }),
    mathBlock: VueNodeViewRenderer(MathBlockNodeView, {
      stopEvent: ({ event }) => isNodeControlEvent(event),
      ignoreMutation: () => true,
    }),
    mathInline: VueNodeViewRenderer(MathInlineNodeView, {
      stopEvent: ({ event }) => isNodeControlEvent(event),
      ignoreMutation: () => true,
    }),
    rawBlock: VueNodeViewRenderer(RawBlockNodeView, {
      stopEvent: ({ event }) => isNodeControlEvent(event),
      ignoreMutation: () => true,
    }),
  }
}
