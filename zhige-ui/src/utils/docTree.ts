import type { DropPosition, NoteNodeType, NoteTreeNode } from '@/types/note'

export const MAX_TREE_DEPTH = 4
export const ROOT_PARENT_ID = '0'

export interface NodeLocation {
  node: NoteTreeNode
  parent: NoteTreeNode | null
  siblings: NoteTreeNode[]
  index: number
}

export interface DropValidationResult {
  allowed: boolean
  reason?: string
  targetParentId?: string
  targetIndex?: number
  isNoOp?: boolean
}

export interface TreeStats {
  total: number
  docs: number
  groups: number
  links: number
  publishedDocs: number
}

export interface TopSectionSubGroup {
  id: string
  title: string
  slug: string
  firstDocSlug: string | null
  docCount: number
}

export interface TopSectionItem {
  id: string
  title: string
  slug: string
  nodeType: NoteNodeType
  firstDocSlug: string | null
  docCount: number
  subGroups: TopSectionSubGroup[]
}

export interface SidebarScope {
  activeSection: NoteTreeNode | null
  scopedNodes: NoteTreeNode[]
  defaultCreateParentId: string
  depthOffset: number
}

export function normalizeParentId(parentId?: string | null): string {
  const trimmed = parentId?.trim() ?? ''
  return trimmed === '' ? ROOT_PARENT_ID : trimmed
}

/** 查找节点及其父节点、同级数组与当前下标 */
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

/** 查找指定节点 */
export function findNodeById(nodes: NoteTreeNode[], targetId: string): NoteTreeNode | null {
  return findNodeLocation(nodes, targetId)?.node ?? null
}

/** 按 slug 查找节点 */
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

/** 查找目录树中第一篇可读 DOC 节点的 slug */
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

/** 计算子树相对高度（叶子节点高度为 1） */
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

/** 判断 candidateId 是否是 ancestor 自身或其后代 */
export function isSelfOrDescendant(ancestor: NoteTreeNode, candidateId: string): boolean {
  if (ancestor.id === candidateId) return true
  if (!ancestor.children?.length) return false
  return ancestor.children.some((child) => isSelfOrDescendant(child, candidateId))
}

/** 收集节点所有祖先 ID（用于自动展开） */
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

/** 收集所有拥有子节点的节点 ID（或全部 GROUP 节点） */
export function collectExpandableIds(nodes: NoteTreeNode[]): string[] {
  const ids: string[] = []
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

/** 统计目录树各类型节点数量 */
export function countTreeNodes(nodes: NoteTreeNode[]): TreeStats {
  const stats: TreeStats = {
    total: 0,
    docs: 0,
    groups: 0,
    links: 0,
    publishedDocs: 0,
  }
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

/** 计算拖放合法性与精确的后端 move 参数（targetIndex 基于移除源节点后的同级索引） */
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

/** 统计专题子树下可见 DOC 节点总数 */
function countSectionDocs(node: NoteTreeNode): number {
  let total = node.nodeType === 'DOC' && node.readable ? 1 : 0
  if (node.children?.length) {
    for (const child of node.children) {
      total += countSectionDocs(child)
    }
  }
  return total
}

/** 提取一级 GROUP 下的二级子目录（depth === 2） */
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

/** 提取顶层（depth === 1）专题列表：所有 GROUP，以及包含子节点的 DOC */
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

function subtreeMatchesSlug(node: NoteTreeNode, slug: string): boolean {
  if (node.nodeType === 'DOC' && node.slug === slug) {
    return true
  }
  if (!node.children?.length) return false
  return node.children.some((child) => subtreeMatchesSlug(child, slug))
}

/** 查找包含指定文章 slug 的顶层（depth === 1）节点 */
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

/** 按 slug 或 id 查找顶层专题节点 */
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

/** 解析当前文章对应的左侧边栏作用域（对齐 vuepress-theme-vdoing 多专题侧栏） */
export function resolveSidebarScope(
  tree: NoteTreeNode[],
  activeSlug: string,
  preferredSectionSlug = '',
): SidebarScope {
  const matchedRoot =
    findRootContainingSlug(tree, activeSlug) ??
    findTopSectionNode(tree, preferredSectionSlug)

  // Case A：当前文档位于顶层 GROUP 下，直接以子节点作为侧栏顶层（无多余缩进）
  if (matchedRoot && matchedRoot.nodeType === 'GROUP') {
    return {
      activeSection: matchedRoot,
      scopedNodes: matchedRoot.children ?? [],
      defaultCreateParentId: matchedRoot.id,
      depthOffset: 1,
    }
  }

  // Case B：当前文档本身是拥有子节点的顶层 DOC
  if (matchedRoot && matchedRoot.nodeType === 'DOC' && (matchedRoot.children?.length ?? 0) > 0) {
    return {
      activeSection: matchedRoot,
      scopedNodes: [matchedRoot],
      defaultCreateParentId: matchedRoot.id,
      depthOffset: 0,
    }
  }

  // Case C：独立顶层叶子 DOC / LINK 或尚未定位到专题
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

/** 计算拖放到指定父节点末尾（根目录或当前专题末尾）时的参数 */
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

/** 计算拖放到根目录末尾时的参数 */
export function validateDropToRootEnd(
  nodes: NoteTreeNode[],
  draggedId: string,
): DropValidationResult {
  return validateDropToParentEnd(nodes, draggedId, ROOT_PARENT_ID)
}
