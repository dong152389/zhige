import type { DropPosition, NoteNodeType, NoteTreeNode } from '@/types/note'

/** 目录树允许的最大层级深度 */
export const MAX_TREE_DEPTH = 4
/** 根节点父 ID 常量标识 */
export const ROOT_PARENT_ID = '0'

/** 节点在目录树中的定位信息 */
export interface NodeLocation {
  node: NoteTreeNode
  parent: NoteTreeNode | null
  siblings: NoteTreeNode[]
  index: number
}

/** 目录树拖拽放置合法性校验结果 */
export interface DropValidationResult {
  allowed: boolean
  reason?: string
  targetParentId?: string
  targetIndex?: number
  isNoOp?: boolean
}

/** 目录树各类型节点统计汇总 */
export interface TreeStats {
  total: number
  docs: number
  groups: number
  links: number
  publishedDocs: number
}

/** 顶层专题下的二级子分组摘要 */
export interface TopSectionSubGroup {
  id: string
  title: string
  slug: string
  firstDocSlug: string | null
  docCount: number
}

/** 顶层导航专题项 */
export interface TopSectionItem {
  id: string
  title: string
  slug: string
  nodeType: NoteNodeType
  firstDocSlug: string | null
  docCount: number
  subGroups: TopSectionSubGroup[]
}

/** 左侧目录边栏的作用域解析结果 */
export interface SidebarScope {
  activeSection: NoteTreeNode | null
  scopedNodes: NoteTreeNode[]
  defaultCreateParentId: string
  depthOffset: number
}

/**
 * 归一化父节点 ID：空值或纯空白统一转换为根父节点标识 `'0'`。
 *
 * @param parentId 原始父节点 ID
 * @returns 归一化后的父节点 ID
 */
export function normalizeParentId(parentId?: string | null): string {
  const trimmed = parentId?.trim() ?? ''
  return trimmed === '' ? ROOT_PARENT_ID : trimmed
}

/**
 * 查找节点及其父节点、同级数组与当前下标。
 *
 * @param nodes 待检索的目录树节点列表
 * @param targetId 目标节点 ID
 * @param parent 当前递归层级对应的父节点
 * @returns 命中时返回定位信息，否则返回 null
 */
export function findNodeLocation(
  nodes: NoteTreeNode[],
  targetId: string,
  parent: NoteTreeNode | null = null,
): NodeLocation | null {
  for (let i = 0; i < nodes.length; i += 1) {
    const node = nodes[i]
    if (!node) continue
    if (node.id === targetId) {
      return { node, parent, siblings: nodes, index: i }
    }
    if (node.children?.length) {
      const found = findNodeLocation(node.children, targetId, node)
      if (found) return found
    }
  }
  return null
}

/**
 * 按 ID 查找指定目录树节点。
 *
 * @param nodes 目录树节点列表
 * @param targetId 目标节点 ID
 * @returns 匹配的节点对象，未找到时返回 null
 */
export function findNodeById(nodes: NoteTreeNode[], targetId: string): NoteTreeNode | null {
  return findNodeLocation(nodes, targetId)?.node ?? null
}

/**
 * 按 slug 查找指定文档节点。
 *
 * @param nodes 目录树节点列表
 * @param slug 目标文档 slug
 * @returns 匹配的 DOC 节点，未找到时返回 null
 */
export function findNodeBySlug(nodes: NoteTreeNode[], slug: string): NoteTreeNode | null {
  for (const node of nodes) {
    if (node.nodeType === 'DOC' && node.slug === slug) {
      return node
    }
    if (node.children?.length) {
      const found = findNodeBySlug(node.children, slug)
      if (found) return found
    }
  }
  return null
}

/**
 * 查找目录树中第一篇可读 DOC 节点的 slug。
 *
 * @param nodes 目录树节点列表
 * @returns 第一篇可读文档的 slug，不存在时返回 null
 */
export function findFirstDocSlug(nodes: NoteTreeNode[]): string | null {
  for (const node of nodes) {
    if (node.nodeType === 'DOC' && node.readable && node.slug) {
      return node.slug
    }
    if (node.children?.length) {
      const found = findFirstDocSlug(node.children)
      if (found) return found
    }
  }
  return null
}

/**
 * 计算子树相对高度（叶子节点高度为 1）。
 *
 * @param node 子树根节点
 * @returns 子树最大层高
 */
export function getSubtreeHeight(node: NoteTreeNode): number {
  if (!node.children || node.children.length === 0) {
    return 1
  }
  let maxChildHeight = 0
  for (const child of node.children) {
    const height = getSubtreeHeight(child)
    if (height > maxChildHeight) {
      maxChildHeight = height
    }
  }
  return 1 + maxChildHeight
}

/**
 * 判断 `candidateId` 是否为 `ancestor` 自身或其后代节点（用于防环校验）。
 *
 * @param ancestor 祖先候选节点
 * @param candidateId 待检测的节点 ID
 * @returns 若为自身或后代则返回 true
 */
export function isSelfOrDescendant(ancestor: NoteTreeNode, candidateId: string): boolean {
  if (ancestor.id === candidateId) return true
  if (!ancestor.children?.length) return false
  return ancestor.children.some((child) => isSelfOrDescendant(child, candidateId))
}

/**
 * 收集目标节点所有祖先节点 ID（用于目录树自动展开）。
 *
 * @param nodes 目录树节点列表
 * @param targetId 目标节点 ID
 * @param path 当前递归累积的祖先 ID 路径
 * @returns 从根到父级的祖先 ID 数组，未找到时返回 null
 */
export function collectAncestorIds(
  nodes: NoteTreeNode[],
  targetId: string,
  path: string[] = [],
): string[] | null {
  for (const node of nodes) {
    if (node.id === targetId) {
      return path
    }
    if (node.children?.length) {
      const found = collectAncestorIds(node.children, targetId, [...path, node.id])
      if (found) return found
    }
  }
  return null
}

/**
 * 收集所有拥有子节点的节点 ID（或全部 GROUP 节点）。
 *
 * @param nodes 目录树节点列表
 * @returns 可展开的节点 ID 列表
 */
export function collectExpandableIds(nodes: NoteTreeNode[]): string[] {
  const ids: string[] = []
  /**
   * 递归遍历节点并收集所有可展开容器 ID。
   *
   * @param list 当前层级的节点列表
   */
  const visit = (list: NoteTreeNode[]) => {
    for (const node of list) {
      if (node.children?.length || node.nodeType === 'GROUP') {
        ids.push(node.id)
      }
      if (node.children?.length) {
        visit(node.children)
      }
    }
  }
  visit(nodes)
  return ids
}

/**
 * 统计目录树各类型节点数量。
 *
 * @param nodes 目录树节点列表
 * @returns 包含总数、文档数、分组数、外链数及已发布文档数的统计对象
 */
export function countTreeNodes(nodes: NoteTreeNode[]): TreeStats {
  const stats: TreeStats = {
    total: 0,
    docs: 0,
    groups: 0,
    links: 0,
    publishedDocs: 0,
  }
  /**
   * 递归遍历目录树并累加各类型节点计数。
   *
   * @param list 当前层级的节点列表
   */
  const visit = (list: NoteTreeNode[]) => {
    for (const node of list) {
      stats.total += 1
      if (node.nodeType === 'DOC') {
        stats.docs += 1
        if (node.isPublished) stats.publishedDocs += 1
      } else if (node.nodeType === 'GROUP') {
        stats.groups += 1
      } else if (node.nodeType === 'LINK') {
        stats.links += 1
      }
      if (node.children?.length) {
        visit(node.children)
      }
    }
  }
  visit(nodes)
  return stats
}

/**
 * 计算拖放合法性与精确的后端 move 参数（`targetIndex` 基于移除源节点后的同级索引）。
 *
 * @param nodes 全站目录树节点列表
 * @param draggedId 被拖拽节点 ID
 * @param targetId 放置目标节点 ID
 * @param position 相对目标节点的放置位置（before / inside / after）
 * @returns 校验结果及目标父节点与同级下标
 */
export function validateTreeDrop(
  nodes: NoteTreeNode[],
  draggedId: string,
  targetId: string,
  position: DropPosition,
): DropValidationResult {
  const draggedLoc = findNodeLocation(nodes, draggedId)
  const targetLoc = findNodeLocation(nodes, targetId)
  if (!draggedLoc || !targetLoc) {
    return { allowed: false, reason: '节点已变更，请刷新' }
  }

  const draggedNode = draggedLoc.node
  const targetNode = targetLoc.node

  if (draggedNode.id === targetNode.id) {
    return { allowed: false, isNoOp: true, reason: '不能移动到自身' }
  }

  if (isSelfOrDescendant(draggedNode, targetNode.id)) {
    return { allowed: false, reason: '不能移入自身子孙节点' }
  }

  const subtreeHeight = getSubtreeHeight(draggedNode)
  const draggedParentId = normalizeParentId(draggedNode.parentId)

  if (position === 'inside') {
    if (targetNode.nodeType === 'LINK') {
      return { allowed: false, reason: '外链不可作为父级' }
    }
    if (targetNode.depth + subtreeHeight > MAX_TREE_DEPTH) {
      return { allowed: false, reason: `超过最大 ${MAX_TREE_DEPTH} 级` }
    }

    const children = targetNode.children ?? []
    const isSameParent = draggedParentId === targetNode.id
    const targetIndex = isSameParent ? Math.max(0, children.length - 1) : children.length
    const isNoOp = isSameParent && draggedLoc.index === children.length - 1

    return {
      allowed: true,
      targetParentId: targetNode.id,
      targetIndex,
      isNoOp,
    }
  }

  // before 或 after：与 targetNode 同级
  const targetParentDepth = targetLoc.parent ? targetLoc.parent.depth : 0
  if (targetParentDepth + subtreeHeight > MAX_TREE_DEPTH) {
    return { allowed: false, reason: `超过最大 ${MAX_TREE_DEPTH} 级` }
  }

  const targetParentId = targetLoc.parent ? targetLoc.parent.id : ROOT_PARENT_ID
  const rawIndex = position === 'before' ? targetLoc.index : targetLoc.index + 1
  const isSameParent = draggedParentId === targetParentId
  const adjustedIndex = isSameParent && draggedLoc.index < rawIndex ? rawIndex - 1 : rawIndex
  const isNoOp = isSameParent && adjustedIndex === draggedLoc.index

  return {
    allowed: true,
    targetParentId,
    targetIndex: Math.max(0, adjustedIndex),
    isNoOp,
  }
}

/**
 * 统计专题子树下可见 DOC 节点总数。
 *
 * @param node 专题根节点
 * @returns 可读文档节点数量
 */
function countSectionDocs(node: NoteTreeNode): number {
  let total = node.nodeType === 'DOC' && node.readable ? 1 : 0
  if (node.children?.length) {
    for (const child of node.children) {
      total += countSectionDocs(child)
    }
  }
  return total
}

/**
 * 提取一级 GROUP 下的二级子目录（`depth === 2`）。
 *
 * @param sectionNode 一级专题分组节点
 * @returns 二级子分组摘要列表
 */
function extractSubGroups(sectionNode: NoteTreeNode): TopSectionSubGroup[] {
  if (sectionNode.nodeType !== 'GROUP' || !sectionNode.children?.length) {
    return []
  }
  const subGroups: TopSectionSubGroup[] = []
  for (const child of sectionNode.children) {
    if (child.depth !== 2) continue
    if (child.nodeType === 'LINK') continue
    if (child.nodeType === 'DOC' && !child.readable) continue
    const firstDocSlug =
      child.nodeType === 'DOC' && child.readable && child.slug
        ? child.slug
        : findFirstDocSlug([child])
    subGroups.push({
      id: child.id,
      title: child.title,
      slug: child.slug,
      firstDocSlug,
      docCount: countSectionDocs(child),
    })
  }
  return subGroups
}

/**
 * 提取顶层（`depth === 1`）专题列表：包含所有 GROUP，以及拥有子节点的 DOC。
 *
 * @param tree 全站目录树根节点列表
 * @returns 顶层导航专题项列表
 */
export function extractTopSections(tree: NoteTreeNode[]): TopSectionItem[] {
  const sections: TopSectionItem[] = []
  for (const node of tree) {
    if (node.depth !== 1) continue
    const isGroup = node.nodeType === 'GROUP'
    const isParentDoc = node.nodeType === 'DOC' && (node.children?.length ?? 0) > 0
    if (!isGroup && !isParentDoc) continue

    sections.push({
      id: node.id,
      title: node.title,
      slug: node.slug,
      nodeType: node.nodeType,
      firstDocSlug: findFirstDocSlug([node]),
      docCount: countSectionDocs(node),
      subGroups: extractSubGroups(node),
    })
  }
  return sections
}

/**
 * 递归判断指定子树是否包含目标文档 slug。
 *
 * @param node 子树根节点
 * @param slug 待匹配的文档 slug
 * @returns 命中时返回 true
 */
function subtreeMatchesSlug(node: NoteTreeNode, slug: string): boolean {
  if (node.nodeType === 'DOC' && node.slug === slug) {
    return true
  }
  if (!node.children?.length) return false
  return node.children.some((child) => subtreeMatchesSlug(child, slug))
}

/**
 * 查找包含指定文章 slug 的顶层（`depth === 1`）节点。
 *
 * @param tree 全站目录树根节点列表
 * @param slug 目标文章 slug
 * @returns 命中的顶层节点，未找到时返回 null
 */
export function findRootContainingSlug(tree: NoteTreeNode[], slug: string): NoteTreeNode | null {
  if (!slug) return null
  for (const node of tree) {
    if (node.depth !== 1) continue
    if (subtreeMatchesSlug(node, slug)) {
      return node
    }
  }
  return null
}

/**
 * 按 slug 或 id 查找顶层专题节点。
 *
 * @param tree 全站目录树根节点列表
 * @param slugOrId 专题 slug 或节点 ID
 * @returns 匹配的顶层专题节点，未找到时返回 null
 */
export function findTopSectionNode(
  tree: NoteTreeNode[],
  slugOrId: string,
): NoteTreeNode | null {
  const key = slugOrId.trim()
  if (!key) return null
  for (const node of tree) {
    if (node.depth !== 1) continue
    const isSection =
      node.nodeType === 'GROUP' ||
      (node.nodeType === 'DOC' && (node.children?.length ?? 0) > 0)
    if (!isSection) continue
    if (node.slug === key || node.id === key) {
      return node
    }
  }
  return null
}

/**
 * 解析当前文章对应的左侧边栏作用域（对齐 vuepress-theme-vdoing 多专题侧栏）。
 *
 * @param tree 全站目录树根节点列表
 * @param activeSlug 当前正在阅读或编辑的文档 slug
 * @param preferredSectionSlug 可选的优先专题 slug 或 ID
 * @returns 左侧边栏展示节点集合、默认新建父节点与缩进深度偏移
 */
export function resolveSidebarScope(
  tree: NoteTreeNode[],
  activeSlug: string,
  preferredSectionSlug = '',
): SidebarScope {
  const matchedRoot =
    findRootContainingSlug(tree, activeSlug) ??
    findTopSectionNode(tree, preferredSectionSlug)

  // 情况 A：当前文档位于顶层 GROUP 下，直接以子节点作为侧栏顶层（无多余缩进）
  if (matchedRoot && matchedRoot.nodeType === 'GROUP') {
    return {
      activeSection: matchedRoot,
      scopedNodes: matchedRoot.children ?? [],
      defaultCreateParentId: matchedRoot.id,
      depthOffset: 1,
    }
  }

  // 情况 B：当前文档本身是拥有子节点的顶层 DOC
  if (matchedRoot && matchedRoot.nodeType === 'DOC' && (matchedRoot.children?.length ?? 0) > 0) {
    return {
      activeSection: matchedRoot,
      scopedNodes: [matchedRoot],
      defaultCreateParentId: matchedRoot.id,
      depthOffset: 0,
    }
  }

  // 情况 C：独立顶层叶子 DOC / LINK 或尚未定位到专题
  const standalone = tree.filter(
    (node) =>
      node.nodeType !== 'GROUP' &&
      !(node.nodeType === 'DOC' && (node.children?.length ?? 0) > 0),
  )

  return {
    activeSection: null,
    scopedNodes: standalone.length > 0 ? standalone : tree,
    defaultCreateParentId: ROOT_PARENT_ID,
    depthOffset: 0,
  }
}

/**
 * 计算拖放到指定父节点末尾（根目录或当前专题末尾）时的参数与合法性。
 *
 * @param nodes 全站目录树节点列表
 * @param draggedId 被拖拽节点 ID
 * @param targetParentId 目标父节点 ID（默认根目录 `'0'`）
 * @returns 拖拽放置校验结果
 */
export function validateDropToParentEnd(
  nodes: NoteTreeNode[],
  draggedId: string,
  targetParentId = ROOT_PARENT_ID,
): DropValidationResult {
  const draggedLoc = findNodeLocation(nodes, draggedId)
  if (!draggedLoc) {
    return { allowed: false, reason: '节点已变更，请刷新' }
  }

  const normalizedTargetParentId = normalizeParentId(targetParentId)
  const draggedParentId = normalizeParentId(draggedLoc.node.parentId)

  if (normalizedTargetParentId === ROOT_PARENT_ID) {
    const isAlreadyRoot = draggedParentId === ROOT_PARENT_ID
    const targetIndex = isAlreadyRoot ? Math.max(0, nodes.length - 1) : nodes.length
    const isNoOp = isAlreadyRoot && draggedLoc.index === nodes.length - 1

    return {
      allowed: true,
      targetParentId: ROOT_PARENT_ID,
      targetIndex,
      isNoOp,
    }
  }

  const parentLoc = findNodeLocation(nodes, normalizedTargetParentId)
  if (!parentLoc) {
    return { allowed: false, reason: '目标专题已变更，请刷新' }
  }

  const parentNode = parentLoc.node
  if (parentNode.nodeType === 'LINK') {
    return { allowed: false, reason: '外链不可作为父级' }
  }

  if (isSelfOrDescendant(draggedLoc.node, parentNode.id)) {
    return { allowed: false, reason: '不能移入自身子孙节点' }
  }

  const subtreeHeight = getSubtreeHeight(draggedLoc.node)
  if (parentNode.depth + subtreeHeight > MAX_TREE_DEPTH) {
    return { allowed: false, reason: `超过最大 ${MAX_TREE_DEPTH} 级` }
  }

  const children = parentNode.children ?? []
  const isSameParent = draggedParentId === parentNode.id
  const targetIndex = isSameParent ? Math.max(0, children.length - 1) : children.length
  const isNoOp = isSameParent && draggedLoc.index === children.length - 1

  return {
    allowed: true,
    targetParentId: parentNode.id,
    targetIndex,
    isNoOp,
  }
}

/**
 * 计算拖放到根目录末尾时的参数与合法性。
 *
 * @param nodes 全站目录树节点列表
 * @param draggedId 被拖拽节点 ID
 * @returns 拖拽放置校验结果
 */
export function validateDropToRootEnd(
  nodes: NoteTreeNode[],
  draggedId: string,
): DropValidationResult {
  return validateDropToParentEnd(nodes, draggedId, ROOT_PARENT_ID)
}
