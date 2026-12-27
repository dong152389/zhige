package com.zhige.module.doc.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.dto.CreateDocNodeRequest;
import com.zhige.module.doc.dto.MoveDocNodeRequest;
import com.zhige.module.doc.dto.UpdateDocNodeRequest;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.event.AfterCommitExecutor;
import com.zhige.module.doc.event.NoteDeletedEvent;
import com.zhige.module.doc.event.NotePublishedEvent;
import com.zhige.module.doc.event.TreeChangedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.vo.NoteTreeNodeVO;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 目录树管理服务，负责节点创建、Markdown 导入、属性更新、防环路与 4 级深度校验的节点移动，以及区分 DIRECT/CASCADE 的逻辑删除。
 */
@Service
@RequiredArgsConstructor
public class NoteTreeService {

    private static final Comparator<DocNode> NODE_ORDER = NoteReaderService.NODE_ORDER;

    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;
    private final AfterCommitExecutor afterCommitExecutor;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 创建新的目录节点（DOC、GROUP 或 LINK），DOC 节点会同步初始化草稿正文记录。
     *
     * @param request 节点创建请求参数
     * @return 创建后的目录节点视图对象
     * @throws BizException 当参数不合法、父节点无效/为外链、深度超限或 slug 冲突时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public NoteTreeNodeVO createNode(CreateDocNodeRequest request) {
        String nodeType = normalizeNodeType(request.getNodeType());
        String title = validateTitle(request.getTitle());
        String visibility = normalizeVisibility(request.getVisibility(), DocConstants.VISIBILITY_PUBLIC);
        Long parentId = parseParentId(request.getParentId());
        int depth = resolveParentDepth(parentId);

        String externalUrl = null;
        if (DocConstants.NODE_TYPE_LINK.equals(nodeType)) {
            externalUrl = validateExternalUrl(request.getExternalUrl());
        }

        String slug = resolveCreateSlug(request.getSlug());
        int sortOrder = computeNextSortOrder(parentId);
        boolean isDoc = DocConstants.NODE_TYPE_DOC.equals(nodeType);
        String category = isDoc ? DocTaxonomyUtils.normalizeCategory(request.getCategory()) : "";
        String tags = isDoc ? DocTaxonomyUtils.serializeTags(request.getTags()) : "";

        DocNode node = DocNode.builder()
                .parentId(parentId)
                .nodeType(nodeType)
                .slug(slug)
                .title(title)
                .externalUrl(externalUrl)
                .visibility(visibility)
                .category(category)
                .tags(tags)
                .sortOrder(sortOrder)
                .depth(depth)
                .isPublished(false)
                .hasUnpublishedChanges(isDoc)
                .currentVersionNo(0)
                .wordCount(0)
                .excerpt("")
                .deletedTs(0L)
                .build();

        try {
            docNodeMapper.insert(node);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCodeConstants.DOC_SLUG_EXISTS);
        }

        if (isDoc) {
            DocContent content = DocContent.builder()
                    .docId(node.getId())
                    .draftContent("# " + title + "\n\n")
                    .publishedContent(null)
                    .publishedTocJson(null)
                    .build();
            docContentMapper.insert(content);
        }

        publishTreeChanged();
        return NoteTreeNodeVO.fromEntity(node, isDoc);
    }

    /**
     * 导入单个 `.md` 或 `.markdown` 文件并生成未发布状态的 DOC 节点。
     *
     * @param file          上传的 Markdown 文件
     * @param rawParentId   原始父节点 ID 字符串（为空或 0 时挂载在顶层）
     * @param rawVisibility 原始可见性字符串（可选）
     * @return 导入生成的文档节点视图对象
     * @throws BizException 当文件为空、超限、扩展名不支持、读取失败、父节点无效或 slug 冲突时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public NoteTreeNodeVO importMarkdown(MultipartFile file, String rawParentId, String rawVisibility) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCodeConstants.MARKDOWN_FILE_EMPTY);
        }
        if (file.getSize() > DocConstants.MAX_MARKDOWN_IMPORT_BYTES) {
            throw new BizException(ErrorCodeConstants.MARKDOWN_FILE_TOO_LARGE);
        }

        String originalFilename = StrUtil.trim(file.getOriginalFilename());
        String baseName = extractBaseFilename(originalFilename);
        if (baseName == null) {
            throw new BizException(ErrorCodeConstants.MARKDOWN_FILE_TYPE_UNSUPPORTED);
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BizException(ErrorCodeConstants.FILE_READ_FAILED);
        }
        if (bytes.length == 0) {
            throw new BizException(ErrorCodeConstants.MARKDOWN_FILE_EMPTY);
        }
        if (bytes.length > DocConstants.MAX_MARKDOWN_IMPORT_BYTES) {
            throw new BizException(ErrorCodeConstants.MARKDOWN_FILE_TOO_LARGE);
        }

        String markdown = new String(bytes, StandardCharsets.UTF_8);
        if (markdown.startsWith("\uFEFF")) {
            markdown = markdown.substring(1);
        }

        Long parentId = parseParentId(rawParentId);
        int depth = resolveParentDepth(parentId);
        String visibility = normalizeVisibility(rawVisibility, DocConstants.VISIBILITY_PUBLIC);
        String title = resolveImportedTitle(markdown, baseName);
        String slug = resolveCreateSlug(null);
        int sortOrder = computeNextSortOrder(parentId);

        DocNode node = DocNode.builder()
                .parentId(parentId)
                .nodeType(DocConstants.NODE_TYPE_DOC)
                .slug(slug)
                .title(title)
                .externalUrl(null)
                .visibility(visibility)
                .category("")
                .tags("")
                .sortOrder(sortOrder)
                .depth(depth)
                .isPublished(false)
                .hasUnpublishedChanges(true)
                .currentVersionNo(0)
                .wordCount(0)
                .excerpt("")
                .deletedTs(0L)
                .build();

        try {
            docNodeMapper.insert(node);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCodeConstants.DOC_SLUG_EXISTS);
        }

        DocContent content = DocContent.builder()
                .docId(node.getId())
                .draftContent(markdown)
                .publishedContent(null)
                .publishedTocJson(null)
                .build();
        docContentMapper.insert(content);

        publishTreeChanged();
        return NoteTreeNodeVO.fromEntity(node, true);
    }

    /**
     * 更新指定目录节点的基础属性，若为已发布文档则在事务提交后同时触发目录树变更与文档发布刷新事件。
     *
     * @param nodeId  目标节点 ID
     * @param request 节点更新请求参数
     * @return 更新后的目录节点视图对象
     * @throws BizException 当节点不存在、参数不合法或 slug 冲突时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public NoteTreeNodeVO updateNode(Long nodeId, UpdateDocNodeRequest request) {
        DocNode node = findActiveNode(nodeId);
        if (node == null) {
            throw new BizException(ErrorCodeConstants.DOC_NODE_NOT_FOUND);
        }

        String title = validateTitle(request.getTitle());
        String slug = node.getSlug();
        if (StrUtil.isNotBlank(request.getSlug())) {
            String candidate = validateSlug(request.getSlug());
            if (!candidate.equals(node.getSlug())) {
                ensureSlugUnique(candidate, nodeId);
                slug = candidate;
            }
        }

        String visibility = node.getVisibility() == null ? DocConstants.VISIBILITY_PUBLIC : node.getVisibility();
        if (StrUtil.isNotBlank(request.getVisibility())) {
            visibility = normalizeVisibility(request.getVisibility(), visibility);
        }

        String externalUrl = node.getExternalUrl();
        if (DocConstants.NODE_TYPE_LINK.equals(node.getNodeType())) {
            if (request.getExternalUrl() != null) {
                externalUrl = validateExternalUrl(request.getExternalUrl());
            } else if (StrUtil.isBlank(externalUrl)) {
                throw new BizException(ErrorCodeConstants.LINK_URL_REQUIRED);
            }
        }

        boolean isDoc = DocConstants.NODE_TYPE_DOC.equals(node.getNodeType());
        String newCategory = null;
        String newTags = null;
        if (isDoc) {
            if (request.getCategory() != null) {
                newCategory = DocTaxonomyUtils.normalizeCategory(request.getCategory());
            }
            if (request.getTags() != null) {
                newTags = DocTaxonomyUtils.serializeTags(request.getTags());
            }
        }

        DocNode patch = new DocNode();
        patch.setId(node.getId());
        patch.setTitle(title);
        patch.setSlug(slug);
        patch.setVisibility(visibility);
        if (DocConstants.NODE_TYPE_LINK.equals(node.getNodeType())) {
            patch.setExternalUrl(externalUrl);
        }
        if (newCategory != null) {
            patch.setCategory(newCategory);
        }
        if (newTags != null) {
            patch.setTags(newTags);
        }
        try {
            docNodeMapper.updateById(patch);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCodeConstants.DOC_SLUG_EXISTS);
        }

        node.setTitle(title);
        node.setSlug(slug);
        node.setVisibility(visibility);
        if (DocConstants.NODE_TYPE_LINK.equals(node.getNodeType())) {
            node.setExternalUrl(externalUrl);
        }
        if (newCategory != null) {
            node.setCategory(newCategory);
        }
        if (newTags != null) {
            node.setTags(newTags);
        }

        boolean isPublishedDoc = isDoc && Boolean.TRUE.equals(node.getIsPublished());
        afterCommitExecutor.execute(() -> {
            eventPublisher.publishEvent(new TreeChangedEvent());
            if (isPublishedDoc) {
                eventPublisher.publishEvent(new NotePublishedEvent(nodeId));
            }
        });
        return NoteTreeNodeVO.fromEntity(node, isDoc);
    }

    /**
     * 移动目录节点至目标父节点与指定索引位置，严格校验外链禁止作父节点、防环路及最大 4 级深度限制，仅持久化发生变化的节点。
     *
     * @param nodeId  待移动节点 ID
     * @param request 移动请求参数
     * @return 移动完成后的完整目录树
     * @throws BizException 当节点或目标父节点不存在、目标父节点为外链、存在环路或移动后深度超过 4 级时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public List<NoteTreeNodeVO> moveNode(Long nodeId, MoveDocNodeRequest request) {
        List<DocNode> allNodes = loadAllActiveNodes();
        Map<Long, DocNode> nodeMap = new HashMap<>(allNodes.size());
        Map<Long, List<DocNode>> childrenMap = new HashMap<>();

        for (DocNode node : allNodes) {
            nodeMap.put(node.getId(), node);
            long parent = node.getParentId() == null ? DocConstants.ROOT_PARENT_ID : node.getParentId();
            childrenMap.computeIfAbsent(parent, ignored -> new ArrayList<>()).add(node);
        }
        childrenMap.values().forEach(list -> list.sort(NODE_ORDER));

        DocNode movingNode = nodeMap.get(nodeId);
        if (movingNode == null) {
            throw new BizException(ErrorCodeConstants.DOC_MOVE_SOURCE_NOT_FOUND);
        }

        Long targetParentId = parseParentId(request.getTargetParentId());
        DocNode targetParent = null;
        if (!Long.valueOf(DocConstants.ROOT_PARENT_ID).equals(targetParentId)) {
            targetParent = nodeMap.get(targetParentId);
            if (targetParent == null) {
                throw new BizException(ErrorCodeConstants.DOC_MOVE_TARGET_PARENT_NOT_FOUND);
            }
            if (DocConstants.NODE_TYPE_LINK.equals(targetParent.getNodeType())) {
                throw new BizException(ErrorCodeConstants.LINK_NODE_CANNOT_BE_PARENT);
            }
        }

        SubtreeInfo subtree = analyzeSubtree(nodeId, childrenMap);
        if (subtree.nodeIds().contains(targetParentId)) {
            throw new BizException(ErrorCodeConstants.DOC_MOVE_INTO_SELF);
        }

        int targetParentDepth = targetParent == null ? 0 : (targetParent.getDepth() == null ? 1 : targetParent.getDepth());
        int newDepth = targetParentDepth + 1;
        if (newDepth + subtree.maxRelativeDepth() > DocConstants.MAX_DEPTH) {
            throw new BizException(ErrorCodeConstants.DOC_MOVE_DEPTH_EXCEEDED);
        }

        Map<Long, NodeSnapshot> snapshots = new HashMap<>(allNodes.size());
        for (DocNode node : allNodes) {
            snapshots.put(node.getId(), new NodeSnapshot(
                    node.getParentId() == null ? DocConstants.ROOT_PARENT_ID : node.getParentId(),
                    node.getDepth() == null ? 1 : node.getDepth(),
                    node.getSortOrder() == null ? 0 : node.getSortOrder()
            ));
        }

        Long oldParentId = movingNode.getParentId() == null ? DocConstants.ROOT_PARENT_ID : movingNode.getParentId();
        int oldDepth = movingNode.getDepth() == null ? 1 : movingNode.getDepth();
        int depthDelta = newDepth - oldDepth;

        List<DocNode> oldSiblings = new ArrayList<>(childrenMap.getOrDefault(oldParentId, List.of()));
        oldSiblings.removeIf(item -> Objects.equals(item.getId(), nodeId));

        List<DocNode> targetSiblings = oldParentId.equals(targetParentId)
                ? oldSiblings
                : new ArrayList<>(childrenMap.getOrDefault(targetParentId, List.of()));

        int rawTargetIndex = request.getTargetIndex() == null ? 0 : request.getTargetIndex();
        int insertIndex = Math.max(0, Math.min(rawTargetIndex, targetSiblings.size()));
        targetSiblings.add(insertIndex, movingNode);

        movingNode.setParentId(targetParentId);
        if (depthDelta != 0) {
            for (Long subtreeId : subtree.nodeIds()) {
                DocNode subNode = nodeMap.get(subtreeId);
                if (subNode != null) {
                    int baseDepth = subNode.getDepth() == null ? 1 : subNode.getDepth();
                    subNode.setDepth(baseDepth + depthDelta);
                }
            }
        }

        for (int i = 0; i < targetSiblings.size(); i++) {
            targetSiblings.get(i).setSortOrder(i * DocConstants.SORT_STEP);
        }
        if (!oldParentId.equals(targetParentId)) {
            for (int i = 0; i < oldSiblings.size(); i++) {
                oldSiblings.get(i).setSortOrder(i * DocConstants.SORT_STEP);
            }
        }

        Map<Long, DocNode> patches = new LinkedHashMap<>();
        for (DocNode node : allNodes) {
            NodeSnapshot before = snapshots.get(node.getId());
            if (!Objects.equals(before.parentId(), node.getParentId())
                    || !Objects.equals(before.depth(), node.getDepth())
                    || !Objects.equals(before.sortOrder(), node.getSortOrder())) {
                DocNode patch = new DocNode();
                patch.setId(node.getId());
                patch.setParentId(node.getParentId());
                patch.setDepth(node.getDepth());
                patch.setSortOrder(node.getSortOrder());
                patches.put(node.getId(), patch);
            }
        }
        for (DocNode patch : patches.values()) {
            docNodeMapper.updateById(patch);
        }

        publishTreeChanged();
        return buildFullTree(allNodes);
    }

    /**
     * 逻辑删除指定目录节点及其全部活跃子节点，将目标节点标记为 {@code DIRECT}、连带子节点标记为 {@code CASCADE}。
     *
     * @param nodeId 待删除节点 ID
     * @throws BizException 当目标节点不存在时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteNode(Long nodeId) {
        List<DocNode> activeNodes = loadAllActiveNodes();
        Map<Long, DocNode> nodeMap = new HashMap<>(activeNodes.size());
        Map<Long, List<DocNode>> childrenMap = new HashMap<>();
        for (DocNode node : activeNodes) {
            nodeMap.put(node.getId(), node);
            long parent = node.getParentId() == null ? DocConstants.ROOT_PARENT_ID : node.getParentId();
            childrenMap.computeIfAbsent(parent, ignored -> new ArrayList<>()).add(node);
        }

        DocNode targetNode = nodeMap.get(nodeId);
        if (targetNode == null) {
            throw new BizException(ErrorCodeConstants.DOC_NODE_NOT_FOUND);
        }

        List<Long> descendantIds = collectActiveDescendants(nodeId, childrenMap);
        List<Long> deletedDocIds = new ArrayList<>();
        if (DocConstants.NODE_TYPE_DOC.equals(targetNode.getNodeType())) {
            deletedDocIds.add(nodeId);
        }
        for (Long descendantId : descendantIds) {
            DocNode descendant = nodeMap.get(descendantId);
            if (descendant != null && DocConstants.NODE_TYPE_DOC.equals(descendant.getNodeType())) {
                deletedDocIds.add(descendantId);
            }
        }
        long now = System.currentTimeMillis();

        DocNode directPatch = new DocNode();
        directPatch.setDeletedTs(now);
        directPatch.setDeleteSource(DocConstants.DELETE_SOURCE_DIRECT);
        docNodeMapper.update(directPatch, new LambdaUpdateWrapper<DocNode>()
                .eq(DocNode::getId, nodeId)
                .eq(DocNode::getDeletedTs, 0L));

        if (!descendantIds.isEmpty()) {
            DocNode cascadePatch = new DocNode();
            cascadePatch.setDeletedTs(now);
            cascadePatch.setDeleteSource(DocConstants.DELETE_SOURCE_CASCADE);
            docNodeMapper.update(cascadePatch, new LambdaUpdateWrapper<DocNode>()
                    .eq(DocNode::getDeletedTs, 0L)
                    .in(DocNode::getId, descendantIds));
        }

        afterCommitExecutor.execute(() -> {
            eventPublisher.publishEvent(new TreeChangedEvent());
            for (Long docId : deletedDocIds) {
                eventPublisher.publishEvent(new NoteDeletedEvent(docId));
            }
        });
    }

    /**
     * 规范化并校验节点可见性设置。
     *
     * @param rawVisibility     原始可见性字符串
     * @param defaultVisibility 输入为空白时使用的默认值
     * @return 大写规范化后的可见性值（PUBLIC 或 PRIVATE）
     * @throws BizException 当可见性不是 PUBLIC 或 PRIVATE 时抛出
     */
    public static String normalizeVisibility(String rawVisibility, String defaultVisibility) {
        if (StrUtil.isBlank(rawVisibility)) {
            return defaultVisibility;
        }
        String normalized = rawVisibility.trim().toUpperCase(Locale.ROOT);
        if (!DocConstants.ALLOWED_VISIBILITIES.contains(normalized)) {
            throw new BizException(ErrorCodeConstants.DOC_VISIBILITY_INVALID);
        }
        return normalized;
    }

    /**
     * 注册在当前事务提交后发布目录树变更事件。
     */
    private void publishTreeChanged() {
        afterCommitExecutor.execute(() -> eventPublisher.publishEvent(new TreeChangedEvent()));
    }

    /**
     * 校验目标父节点合法性并计算新建节点所处的层级深度。
     *
     * @param parentId 父节点 ID（为 {@link DocConstants#ROOT_PARENT_ID} 时返回深度 1）
     * @return 新节点应有的层级深度（1-4）
     * @throws BizException 当父节点不存在、为 LINK 类型或子层级超过 4 级时抛出
     */
    private int resolveParentDepth(Long parentId) {
        if (Long.valueOf(DocConstants.ROOT_PARENT_ID).equals(parentId)) {
            return 1;
        }
        DocNode parent = findActiveNode(parentId);
        if (parent == null) {
            throw new BizException(ErrorCodeConstants.PARENT_NODE_NOT_FOUND);
        }
        if (DocConstants.NODE_TYPE_LINK.equals(parent.getNodeType())) {
            throw new BizException(ErrorCodeConstants.LINK_NODE_CANNOT_BE_PARENT);
        }
        int parentDepth = parent.getDepth() == null ? 1 : parent.getDepth();
        int depth = parentDepth + 1;
        if (depth > DocConstants.MAX_DEPTH) {
            throw new BizException(ErrorCodeConstants.DOC_DEPTH_EXCEEDED);
        }
        return depth;
    }

    /**
     * 校验上传文件名是否为 `.md` 或 `.markdown` 并提取去除路径与扩展名后的基础文件名。
     *
     * @param originalFilename 原始上传文件名
     * @return 去除扩展名后的基础文件名；若为空或扩展名不支持则返回 {@code null}
     */
    private String extractBaseFilename(String originalFilename) {
        if (StrUtil.isBlank(originalFilename)) {
            return null;
        }
        int lastSlash = Math.max(originalFilename.lastIndexOf('/'), originalFilename.lastIndexOf('\\'));
        String fileName = lastSlash >= 0 ? originalFilename.substring(lastSlash + 1) : originalFilename;
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".markdown")) {
            return fileName.substring(0, fileName.length() - ".markdown".length()).trim();
        }
        if (lower.endsWith(".md")) {
            return fileName.substring(0, fileName.length() - ".md".length()).trim();
        }
        return null;
    }

    /**
     * 确定导入文档的初始标题：优先取正文首个 H1 标题，其次取文件名，兜底为「导入文档」，并截断至 128 字符。
     *
     * @param markdown     导入的 Markdown 正文
     * @param baseFilename 去除扩展名后的基础文件名
     * @return 规范化后的文档标题
     */
    private String resolveImportedTitle(String markdown, String baseFilename) {
        String title = MarkdownTocExtractor.extractFirstH1(markdown);
        if (StrUtil.isBlank(title)) {
            title = StrUtil.trim(baseFilename);
        }
        if (StrUtil.isBlank(title)) {
            return "导入文档";
        }
        return title.length() > 128 ? title.substring(0, 128) : title;
    }

    /**
     * 查询全部未删除的活跃目录节点并按排序序号与 ID 升序排列。
     *
     * @return 活跃目录节点列表
     */
    private List<DocNode> loadAllActiveNodes() {
        List<DocNode> nodes = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getDeletedTs, 0L)
                .orderByAsc(DocNode::getSortOrder)
                .orderByAsc(DocNode::getId));
        return CollUtil.isEmpty(nodes) ? List.of() : nodes;
    }

    /**
     * 按节点 ID 查询单条未删除的活跃目录节点。
     *
     * @param nodeId 节点 ID
     * @return 活跃目录节点实体；不存在时返回 {@code null}
     */
    private DocNode findActiveNode(Long nodeId) {
        return docNodeMapper.selectOne(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getId, nodeId)
                .eq(DocNode::getDeletedTs, 0L)
                .last("LIMIT 1"));
    }

    /**
     * 将全部活跃目录节点构建为站长态完整目录树（包含未发布与私密节点）。
     *
     * @param nodes 活跃目录节点列表
     * @return 完整目录树根节点列表
     */
    private List<NoteTreeNodeVO> buildFullTree(List<DocNode> nodes) {
        if (CollUtil.isEmpty(nodes)) {
            return List.of();
        }
        List<DocNode> sorted = new ArrayList<>(nodes);
        sorted.sort(NODE_ORDER);

        Map<Long, NoteTreeNodeVO> voMap = new LinkedHashMap<>(sorted.size());
        for (DocNode node : sorted) {
            boolean readable = DocConstants.NODE_TYPE_DOC.equals(node.getNodeType());
            voMap.put(node.getId(), NoteTreeNodeVO.fromEntity(node, readable));
        }

        List<NoteTreeNodeVO> roots = new ArrayList<>();
        for (DocNode node : sorted) {
            NoteTreeNodeVO vo = voMap.get(node.getId());
            long parentId = node.getParentId() == null ? DocConstants.ROOT_PARENT_ID : node.getParentId();
            NoteTreeNodeVO parentVo = parentId == DocConstants.ROOT_PARENT_ID ? null : voMap.get(parentId);
            if (parentVo != null) {
                parentVo.getChildren().add(vo);
            } else {
                roots.add(vo);
            }
        }
        return roots;
    }

    /**
     * 广度优先分析指定节点及其整个子树，收集子树全部节点 ID 与相对最大深度。
     *
     * @param rootId      子树根节点 ID
     * @param childrenMap 按父节点 ID 分组的子节点映射
     * @return 包含子树节点集合与相对最大深度的分析结果
     */
    private SubtreeInfo analyzeSubtree(Long rootId, Map<Long, List<DocNode>> childrenMap) {
        Set<Long> visited = new HashSet<>();
        Deque<DepthEntry> queue = new ArrayDeque<>();
        visited.add(rootId);
        queue.add(new DepthEntry(rootId, 0));

        int maxRelativeDepth = 0;
        while (!queue.isEmpty()) {
            DepthEntry current = queue.poll();
            if (current.relativeDepth() > maxRelativeDepth) {
                maxRelativeDepth = current.relativeDepth();
            }
            for (DocNode child : childrenMap.getOrDefault(current.nodeId(), List.of())) {
                if (visited.add(child.getId())) {
                    queue.add(new DepthEntry(child.getId(), current.relativeDepth() + 1));
                }
            }
        }
        return new SubtreeInfo(visited, maxRelativeDepth);
    }

    /**
     * 广度优先收集指定节点下的全部活跃后代节点 ID（不含节点自身）。
     *
     * @param rootId      起始节点 ID
     * @param childrenMap 按父节点 ID 分组的子节点映射
     * @return 全部后代节点 ID 列表
     */
    private List<Long> collectActiveDescendants(Long rootId, Map<Long, List<DocNode>> childrenMap) {
        List<Long> descendants = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        Deque<Long> queue = new ArrayDeque<>();
        visited.add(rootId);
        queue.add(rootId);

        while (!queue.isEmpty()) {
            Long currentId = queue.poll();
            for (DocNode child : childrenMap.getOrDefault(currentId, List.of())) {
                if (visited.add(child.getId())) {
                    descendants.add(child.getId());
                    queue.add(child.getId());
                }
            }
        }
        return descendants;
    }

    /**
     * 计算指定父节点下新增子节点的默认排序序号。
     *
     * @param parentId 父节点 ID
     * @return 新节点应使用的排序序号
     */
    private int computeNextSortOrder(Long parentId) {
        List<DocNode> siblings = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .select(DocNode::getSortOrder)
                .eq(DocNode::getParentId, parentId)
                .eq(DocNode::getDeletedTs, 0L)
                .orderByDesc(DocNode::getSortOrder)
                .last("LIMIT 1"));
        if (CollUtil.isEmpty(siblings)) {
            return 0;
        }
        Integer maxSort = siblings.getFirst().getSortOrder();
        return (maxSort == null ? 0 : maxSort) + DocConstants.SORT_STEP;
    }

    /**
     * 解析创建节点时的唯一路径标识（slug）；若未指定则自动生成不冲突的随机 slug。
     *
     * @param rawSlug 用户传入的原始 slug（可为空）
     * @return 唯一且符合格式要求的 slug
     * @throws BizException 当自定义 slug 格式不合法或已存在时抛出
     */
    private String resolveCreateSlug(String rawSlug) {
        if (StrUtil.isNotBlank(rawSlug)) {
            String slug = validateSlug(rawSlug);
            ensureSlugUnique(slug, null);
            return slug;
        }
        for (int attempt = 0; attempt < 5; attempt++) {
            String candidate = "doc-" + IdUtil.fastSimpleUUID().substring(0, 8);
            if (!slugExists(candidate, null)) {
                return candidate;
            }
        }
        return "doc-" + IdUtil.fastSimpleUUID().substring(0, 12);
    }

    /**
     * 校验指定 slug 在未删除节点中是否唯一。
     *
     * @param slug          待校验的 slug
     * @param excludeNodeId 排除比对的节点 ID（新建时传 {@code null}）
     * @throws BizException 当已存在相同 slug 的活跃节点时抛出
     */
    private void ensureSlugUnique(String slug, Long excludeNodeId) {
        if (slugExists(slug, excludeNodeId)) {
            throw new BizException(ErrorCodeConstants.DOC_SLUG_EXISTS);
        }
    }

    /**
     * 检查指定 slug 是否已被其他活跃节点占用。
     *
     * @param slug          待检查的 slug
     * @param excludeNodeId 排除比对的节点 ID（可为 {@code null}）
     * @return 若已存在冲突节点则返回 {@code true}，否则返回 {@code false}
     */
    private boolean slugExists(String slug, Long excludeNodeId) {
        LambdaQueryWrapper<DocNode> wrapper = new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getSlug, slug)
                .eq(DocNode::getDeletedTs, 0L);
        if (excludeNodeId != null) {
            wrapper.ne(DocNode::getId, excludeNodeId);
        }
        Long count = docNodeMapper.selectCount(wrapper);
        return count != null && count > 0;
    }

    /**
     * 规范化并校验目录节点类型。
     *
     * @param rawType 原始节点类型字符串
     * @return 大写规范化后的节点类型（DOC、GROUP 或 LINK）
     * @throws BizException 当节点类型为空或不在允许列表中时抛出
     */
    private String normalizeNodeType(String rawType) {
        if (StrUtil.isBlank(rawType)) {
            throw new BizException(ErrorCodeConstants.DOC_NODE_TYPE_REQUIRED);
        }
        String normalized = rawType.trim().toUpperCase(Locale.ROOT);
        if (!DocConstants.ALLOWED_NODE_TYPES.contains(normalized)) {
            throw new BizException(ErrorCodeConstants.DOC_NODE_TYPE_UNSUPPORTED);
        }
        return normalized;
    }

    /**
     * 清洗并校验节点标题长度（1-128 字符）。
     *
     * @param rawTitle 原始标题字符串
     * @return 去除首尾空白后的合法标题
     * @throws BizException 当标题为空白或超过 128 个字符时抛出
     */
    private String validateTitle(String rawTitle) {
        String title = StrUtil.trim(rawTitle);
        if (StrUtil.isBlank(title) || title.length() > 128) {
            throw new BizException(ErrorCodeConstants.DOC_TITLE_LENGTH_INVALID);
        }
        return title;
    }

    /**
     * 清洗并校验路径标识（slug）格式。
     *
     * @param rawSlug 原始 slug 字符串
     * @return 去除首尾空白后的合法 slug
     * @throws BizException 当 slug 为空或不匹配 {@link DocConstants#SLUG_PATTERN} 时抛出
     */
    private String validateSlug(String rawSlug) {
        String slug = StrUtil.trim(rawSlug);
        if (StrUtil.isBlank(slug) || !DocConstants.SLUG_PATTERN.matcher(slug).matches()) {
            throw new BizException(ErrorCodeConstants.DOC_SLUG_FORMAT_INVALID);
        }
        return slug;
    }

    /**
     * 解析父节点 ID 字符串；为空白或 {@code "0"} 时返回根节点 ID {@link DocConstants#ROOT_PARENT_ID}。
     *
     * @param rawParentId 原始父节点 ID 字符串
     * @return 解析后的长整型父节点 ID
     * @throws BizException 当父节点 ID 为负数或格式非法时抛出
     */
    private Long parseParentId(String rawParentId) {
        if (StrUtil.isBlank(rawParentId)) {
            return DocConstants.ROOT_PARENT_ID;
        }
        String trimmed = rawParentId.trim();
        if ("0".equals(trimmed)) {
            return DocConstants.ROOT_PARENT_ID;
        }
        try {
            long parsed = Long.parseLong(trimmed);
            if (parsed < 0L) {
                throw new BizException(ErrorCodeConstants.PARENT_ID_INVALID);
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCodeConstants.PARENT_ID_FORMAT_INVALID);
        }
    }

    /**
     * 校验外链节点跳转地址，仅允许无控制字符与空白字符的合法 HTTP/HTTPS URL。
     *
     * @param rawUrl 原始外链地址
     * @return 去除首尾空白后的合法外链 URL
     * @throws BizException 当地址为空、超长、包含非法字符或协议不受支持时抛出
     */
    private String validateExternalUrl(String rawUrl) {
        String url = StrUtil.trim(rawUrl);
        if (StrUtil.isBlank(url) || url.length() > 512) {
            throw new BizException(ErrorCodeConstants.LINK_URL_LENGTH_INVALID);
        }
        for (int i = 0; i < url.length(); i++) {
            char ch = url.charAt(i);
            if (Character.isWhitespace(ch) || Character.isISOControl(ch)) {
                throw new BizException(ErrorCodeConstants.LINK_URL_INVALID);
            }
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            throw new BizException(ErrorCodeConstants.LINK_URL_SCHEME_UNSUPPORTED);
        }
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            if (scheme == null
                    || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))
                    || StrUtil.isBlank(uri.getHost())) {
                throw new BizException(ErrorCodeConstants.LINK_URL_INVALID);
            }
            return url;
        } catch (IllegalArgumentException ex) {
            throw new BizException(ErrorCodeConstants.LINK_URL_INVALID);
        }
    }

    /**
     * 子树广度优先遍历时使用的深度队列项。
     *
     * @param nodeId        节点 ID
     * @param relativeDepth 相对移动根节点的深度偏移
     */
    private record DepthEntry(Long nodeId, int relativeDepth) {
    }

    /**
     * 子树结构分析结果。
     *
     * @param nodeIds          子树内全部节点 ID 集合（含根节点自身）
     * @param maxRelativeDepth 子树相对根节点的最大深度
     */
    private record SubtreeInfo(Set<Long> nodeIds, int maxRelativeDepth) {
    }

    /**
     * 节点移动前的关键字段快照，用于精确识别需要落库的变更记录。
     *
     * @param parentId  移动前的父节点 ID
     * @param depth     移动前的层级深度
     * @param sortOrder 移动前的排序序号
     */
    private record NodeSnapshot(Long parentId, Integer depth, Integer sortOrder) {
    }
}
