package com.zhige.module.doc.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhige.common.api.ErrorCode;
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

@Service
@RequiredArgsConstructor
public class NoteTreeService {

    private static final Comparator<DocNode> NODE_ORDER = NoteReaderService.NODE_ORDER;

    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;
    private final AfterCommitExecutor afterCommitExecutor;
    private final ApplicationEventPublisher eventPublisher;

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
            throw new BizException(ErrorCode.BAD_REQUEST, "节点路径标识已存在");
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

    @Transactional(rollbackFor = Exception.class)
    public NoteTreeNodeVO importMarkdown(MultipartFile file, String rawParentId, String rawVisibility) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上传的 Markdown 文件不能为空");
        }
        if (file.getSize() > DocConstants.MAX_MARKDOWN_IMPORT_BYTES) {
            throw new BizException(ErrorCode.BAD_REQUEST, "Markdown 文件大小不能超过 5MB");
        }

        String originalFilename = StrUtil.trim(file.getOriginalFilename());
        String baseName = extractBaseFilename(originalFilename);
        if (baseName == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "仅支持导入 .md 或 .markdown 文件");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "读取上传文件失败");
        }
        if (bytes.length == 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上传的 Markdown 文件不能为空");
        }
        if (bytes.length > DocConstants.MAX_MARKDOWN_IMPORT_BYTES) {
            throw new BizException(ErrorCode.BAD_REQUEST, "Markdown 文件大小不能超过 5MB");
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
            throw new BizException(ErrorCode.BAD_REQUEST, "节点路径标识已存在");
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

    @Transactional(rollbackFor = Exception.class)
    public NoteTreeNodeVO updateNode(Long nodeId, UpdateDocNodeRequest request) {
        DocNode node = findActiveNode(nodeId);
        if (node == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "目录节点不存在");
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
                throw new BizException(ErrorCode.BAD_REQUEST, "外链地址不能为空");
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
            throw new BizException(ErrorCode.BAD_REQUEST, "节点路径标识已存在");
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
            throw new BizException(ErrorCode.NOT_FOUND, "待移动节点不存在");
        }

        Long targetParentId = parseParentId(request.getTargetParentId());
        DocNode targetParent = null;
        if (!Long.valueOf(DocConstants.ROOT_PARENT_ID).equals(targetParentId)) {
            targetParent = nodeMap.get(targetParentId);
            if (targetParent == null) {
                throw new BizException(ErrorCode.NOT_FOUND, "目标父节点不存在");
            }
            if (DocConstants.NODE_TYPE_LINK.equals(targetParent.getNodeType())) {
                throw new BizException(ErrorCode.BAD_REQUEST, "外链节点不能作为父节点");
            }
        }

        SubtreeInfo subtree = analyzeSubtree(nodeId, childrenMap);
        if (subtree.nodeIds().contains(targetParentId)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不能将节点移动到自身或其子节点下");
        }

        int targetParentDepth = targetParent == null ? 0 : (targetParent.getDepth() == null ? 1 : targetParent.getDepth());
        int newDepth = targetParentDepth + 1;
        if (newDepth + subtree.maxRelativeDepth() > DocConstants.MAX_DEPTH) {
            throw new BizException(ErrorCode.BAD_REQUEST, "移动后目录层级深度不能超过 4 级");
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
            throw new BizException(ErrorCode.NOT_FOUND, "目录节点不存在");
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

    public static String normalizeVisibility(String rawVisibility, String defaultVisibility) {
        if (StrUtil.isBlank(rawVisibility)) {
            return defaultVisibility;
        }
        String normalized = rawVisibility.trim().toUpperCase(Locale.ROOT);
        if (!DocConstants.ALLOWED_VISIBILITIES.contains(normalized)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "可见性仅支持 PUBLIC 或 PRIVATE");
        }
        return normalized;
    }

    private void publishTreeChanged() {
        afterCommitExecutor.execute(() -> eventPublisher.publishEvent(new TreeChangedEvent()));
    }

    private int resolveParentDepth(Long parentId) {
        if (Long.valueOf(DocConstants.ROOT_PARENT_ID).equals(parentId)) {
            return 1;
        }
        DocNode parent = findActiveNode(parentId);
        if (parent == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "父节点不存在");
        }
        if (DocConstants.NODE_TYPE_LINK.equals(parent.getNodeType())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "外链节点不能作为父节点");
        }
        int parentDepth = parent.getDepth() == null ? 1 : parent.getDepth();
        int depth = parentDepth + 1;
        if (depth > DocConstants.MAX_DEPTH) {
            throw new BizException(ErrorCode.BAD_REQUEST, "目录层级深度不能超过 4 级");
        }
        return depth;
    }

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

    private List<DocNode> loadAllActiveNodes() {
        List<DocNode> nodes = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getDeletedTs, 0L)
                .orderByAsc(DocNode::getSortOrder)
                .orderByAsc(DocNode::getId));
        return CollUtil.isEmpty(nodes) ? List.of() : nodes;
    }

    private DocNode findActiveNode(Long nodeId) {
        return docNodeMapper.selectOne(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getId, nodeId)
                .eq(DocNode::getDeletedTs, 0L)
                .last("LIMIT 1"));
    }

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

    private void ensureSlugUnique(String slug, Long excludeNodeId) {
        if (slugExists(slug, excludeNodeId)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "节点路径标识已存在");
        }
    }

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

    private String normalizeNodeType(String rawType) {
        if (StrUtil.isBlank(rawType)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "节点类型不能为空");
        }
        String normalized = rawType.trim().toUpperCase(Locale.ROOT);
        if (!DocConstants.ALLOWED_NODE_TYPES.contains(normalized)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的节点类型");
        }
        return normalized;
    }

    private String validateTitle(String rawTitle) {
        String title = StrUtil.trim(rawTitle);
        if (StrUtil.isBlank(title) || title.length() > 128) {
            throw new BizException(ErrorCode.BAD_REQUEST, "节点标题长度需在 1-128 个字符之间");
        }
        return title;
    }

    private String validateSlug(String rawSlug) {
        String slug = StrUtil.trim(rawSlug);
        if (StrUtil.isBlank(slug) || !DocConstants.SLUG_PATTERN.matcher(slug).matches()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "节点路径标识需为 1-64 位字母、数字、短横线或下划线");
        }
        return slug;
    }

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
                throw new BizException(ErrorCode.BAD_REQUEST, "父节点 ID 不合法");
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "父节点 ID 格式不正确");
        }
    }

    private String validateExternalUrl(String rawUrl) {
        String url = StrUtil.trim(rawUrl);
        if (StrUtil.isBlank(url) || url.length() > 512) {
            throw new BizException(ErrorCode.BAD_REQUEST, "外链地址不能为空且不超过 512 个字符");
        }
        for (int i = 0; i < url.length(); i++) {
            char ch = url.charAt(i);
            if (Character.isWhitespace(ch) || Character.isISOControl(ch)) {
                throw new BizException(ErrorCode.BAD_REQUEST, "外链地址格式不合法");
            }
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "外链地址仅支持 http:// 或 https://");
        }
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            if (scheme == null
                    || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))
                    || StrUtil.isBlank(uri.getHost())) {
                throw new BizException(ErrorCode.BAD_REQUEST, "外链地址格式不合法");
            }
            return url;
        } catch (IllegalArgumentException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "外链地址格式不合法");
        }
    }

    private record DepthEntry(Long nodeId, int relativeDepth) {
    }

    private record SubtreeInfo(Set<Long> nodeIds, int maxRelativeDepth) {
    }

    private record NodeSnapshot(Long parentId, Integer depth, Integer sortOrder) {
    }
}
