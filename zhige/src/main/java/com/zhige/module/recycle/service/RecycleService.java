package com.zhige.module.recycle.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.entity.DocVersion;
import com.zhige.module.doc.event.AfterCommitExecutor;
import com.zhige.module.doc.event.NotePublishedEvent;
import com.zhige.module.doc.event.TreeChangedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.mapper.DocVersionMapper;
import com.zhige.module.doc.service.NoteReaderService;
import com.zhige.module.recycle.constant.RecycleConstants;
import com.zhige.module.recycle.dto.RecycleActionRequest;
import com.zhige.module.recycle.vo.RecycleNodeVO;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

@Service
@RequiredArgsConstructor
public class RecycleService {

    private static final int MAX_SLUG_LENGTH = 64;

    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;
    private final DocVersionMapper docVersionMapper;
    private final AfterCommitExecutor afterCommitExecutor;
    private final ApplicationEventPublisher eventPublisher;

    public List<RecycleNodeVO> getRecycleNodes() {
        List<DocNode> directNodes = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getDeleteSource, DocConstants.DELETE_SOURCE_DIRECT)
                .gt(DocNode::getDeletedTs, 0L)
                .orderByDesc(DocNode::getDeletedTs)
                .orderByDesc(DocNode::getId));

        if (CollUtil.isEmpty(directNodes)) {
            return List.of();
        }

        // Load only lightweight metadata for CASCADE nodes to compute same-batch descendant counts.
        List<DocNode> cascadeNodes = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .select(DocNode::getId, DocNode::getParentId, DocNode::getDeletedTs)
                .eq(DocNode::getDeleteSource, DocConstants.DELETE_SOURCE_CASCADE)
                .gt(DocNode::getDeletedTs, 0L));

        Map<Long, Map<Long, List<DocNode>>> cascadeChildrenByBatch = new HashMap<>();
        if (CollUtil.isNotEmpty(cascadeNodes)) {
            for (DocNode cascade : cascadeNodes) {
                if (cascade.getDeletedTs() == null) {
                    continue;
                }
                long parentId = cascade.getParentId() == null ? DocConstants.ROOT_PARENT_ID : cascade.getParentId();
                cascadeChildrenByBatch
                        .computeIfAbsent(cascade.getDeletedTs(), ignored -> new HashMap<>())
                        .computeIfAbsent(parentId, ignored -> new ArrayList<>())
                        .add(cascade);
            }
        }

        List<RecycleNodeVO> nodeVOs = new ArrayList<>(directNodes.size());
        for (DocNode direct : directNodes) {
            long deletedTs = direct.getDeletedTs() == null ? 0L : direct.getDeletedTs();
            Map<Long, List<DocNode>> childrenMap = cascadeChildrenByBatch.getOrDefault(deletedTs, Map.of());
            int childCount = countCascadeDescendants(direct.getId(), childrenMap);

            nodeVOs.add(RecycleNodeVO.builder()
                    .id(String.valueOf(direct.getId()))
                    .nodeType(direct.getNodeType())
                    .title(direct.getTitle())
                    .slug(direct.getSlug())
                    .visibility(NoteReaderService.effectiveVisibility(direct))
                    .childCount(childCount)
                    .deletedAt(toLocalDateTime(deletedTs))
                    .expiresAt(toLocalDateTime(deletedTs + RecycleConstants.RETENTION_MILLIS))
                    .build());
        }
        return nodeVOs;
    }

    @Transactional(rollbackFor = Exception.class)
    public void restoreNode(RecycleActionRequest request) {
        if (request == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请求参数不能为空");
        }
        Long nodeId = parseItemId(request.getItemId());

        DocNode rootNode = docNodeMapper.selectById(nodeId);
        if (rootNode == null || rootNode.getDeletedTs() == null || rootNode.getDeletedTs() <= 0L) {
            throw new BizException(ErrorCode.NOT_FOUND, "回收站中未找到该节点");
        }
        if (!DocConstants.DELETE_SOURCE_DIRECT.equals(rootNode.getDeleteSource())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "只能恢复主动删除的节点");
        }

        long batchTs = rootNode.getDeletedTs();
        List<BatchNodeEntry> restoreBatch = collectSameBatchCascadeTree(rootNode, batchTs);
        int subtreeHeight = 0;
        for (BatchNodeEntry entry : restoreBatch) {
            if (entry.relativeDepth() > subtreeHeight) {
                subtreeHeight = entry.relativeDepth();
            }
        }

        List<DocNode> activeNodes = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getDeletedTs, 0L));
        Map<Long, DocNode> activeNodeMap = new HashMap<>();
        Set<String> usedSlugs = new HashSet<>();
        Map<Long, Integer> maxSortByParent = new HashMap<>();
        if (CollUtil.isNotEmpty(activeNodes)) {
            for (DocNode active : activeNodes) {
                activeNodeMap.put(active.getId(), active);
                if (StrUtil.isNotBlank(active.getSlug())) {
                    usedSlugs.add(active.getSlug());
                }
                long parent = active.getParentId() == null ? DocConstants.ROOT_PARENT_ID : active.getParentId();
                int sort = active.getSortOrder() == null ? 0 : active.getSortOrder();
                maxSortByParent.merge(parent, sort, Math::max);
            }
        }

        long originalParentId = rootNode.getParentId() == null ? DocConstants.ROOT_PARENT_ID : rootNode.getParentId();
        long targetParentId = DocConstants.ROOT_PARENT_ID;
        int newRootDepth = 1;
        if (originalParentId != DocConstants.ROOT_PARENT_ID) {
            DocNode candidateParent = activeNodeMap.get(originalParentId);
            if (candidateParent != null && !DocConstants.NODE_TYPE_LINK.equals(candidateParent.getNodeType())) {
                int parentDepth = candidateParent.getDepth() == null ? 1 : candidateParent.getDepth();
                if (parentDepth + 1 + subtreeHeight <= DocConstants.MAX_DEPTH) {
                    targetParentId = originalParentId;
                    newRootDepth = parentDepth + 1;
                }
            }
        }

        int targetSortOrder = maxSortByParent.containsKey(targetParentId)
                ? maxSortByParent.get(targetParentId) + DocConstants.SORT_STEP
                : 0;

        List<Long> restoredPublishedDocIds = new ArrayList<>();
        try {
            for (int i = 0; i < restoreBatch.size(); i++) {
                BatchNodeEntry entry = restoreBatch.get(i);
                DocNode target = entry.node();
                boolean isRoot = i == 0;
                String finalSlug = resolveCollisionFreeSlug(target.getSlug(), usedSlugs::contains);
                usedSlugs.add(finalSlug);
                int newDepth = newRootDepth + entry.relativeDepth();

                LambdaUpdateWrapper<DocNode> uw = new LambdaUpdateWrapper<DocNode>()
                        .eq(DocNode::getId, target.getId())
                        .eq(DocNode::getDeletedTs, batchTs)
                        .set(DocNode::getDeletedTs, 0L)
                        .set(DocNode::getDeleteSource, null)
                        .set(DocNode::getDepth, newDepth)
                        .set(DocNode::getSlug, finalSlug);
                if (isRoot) {
                    uw.set(DocNode::getParentId, targetParentId)
                            .set(DocNode::getSortOrder, targetSortOrder);
                }
                docNodeMapper.update(null, uw);

                if (DocConstants.NODE_TYPE_DOC.equals(target.getNodeType())
                        && Boolean.TRUE.equals(target.getIsPublished())) {
                    restoredPublishedDocIds.add(target.getId());
                }
            }
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "节点路径标识冲突，请重试");
        }

        afterCommitExecutor.execute(() -> {
            eventPublisher.publishEvent(new TreeChangedEvent());
            for (Long docId : restoredPublishedDocIds) {
                eventPublisher.publishEvent(new NotePublishedEvent(docId));
            }
        });
    }

    @Transactional(rollbackFor = Exception.class)
    public void purgeNode(String rawItemId) {
        Long nodeId = parseItemId(rawItemId);
        DocNode rootNode = docNodeMapper.selectById(nodeId);
        if (rootNode == null || rootNode.getDeletedTs() == null || rootNode.getDeletedTs() <= 0L) {
            throw new BizException(ErrorCode.NOT_FOUND, "回收站中未找到该节点");
        }
        if (!DocConstants.DELETE_SOURCE_DIRECT.equals(rootNode.getDeleteSource())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "只能彻底删除主动删除的节点");
        }

        List<BatchNodeEntry> batch = collectSameBatchCascadeTree(rootNode, rootNode.getDeletedTs());
        List<Long> targetIds = batch.stream().map(entry -> entry.node().getId()).toList();

        docVersionMapper.delete(new LambdaQueryWrapper<DocVersion>().in(DocVersion::getDocId, targetIds));
        docContentMapper.delete(new LambdaQueryWrapper<DocContent>().in(DocContent::getDocId, targetIds));
        docNodeMapper.delete(new LambdaQueryWrapper<DocNode>().in(DocNode::getId, targetIds));
    }

    @Transactional(rollbackFor = Exception.class)
    public int purgeExpiredItems(long cutoffTs) {
        List<DocNode> expiredNodes = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .select(DocNode::getId)
                .gt(DocNode::getDeletedTs, 0L)
                .lt(DocNode::getDeletedTs, cutoffTs));

        if (CollUtil.isEmpty(expiredNodes)) {
            return 0;
        }

        List<Long> expiredNodeIds = new ArrayList<>(expiredNodes.size());
        for (DocNode node : expiredNodes) {
            if (node.getId() != null) {
                expiredNodeIds.add(node.getId());
            }
        }
        if (expiredNodeIds.isEmpty()) {
            return 0;
        }

        docVersionMapper.delete(new LambdaQueryWrapper<DocVersion>().in(DocVersion::getDocId, expiredNodeIds));
        docContentMapper.delete(new LambdaQueryWrapper<DocContent>().in(DocContent::getDocId, expiredNodeIds));
        docNodeMapper.delete(new LambdaQueryWrapper<DocNode>().in(DocNode::getId, expiredNodeIds));
        return expiredNodeIds.size();
    }

    private List<BatchNodeEntry> collectSameBatchCascadeTree(DocNode rootNode, long batchTs) {
        // Strictly match same deletedTs + CASCADE so historically DIRECT-deleted or other-batch rows are NEVER touched.
        List<DocNode> cascadeCandidates = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getDeletedTs, batchTs)
                .eq(DocNode::getDeleteSource, DocConstants.DELETE_SOURCE_CASCADE));

        Map<Long, List<DocNode>> childrenMap = new HashMap<>();
        if (CollUtil.isNotEmpty(cascadeCandidates)) {
            for (DocNode candidate : cascadeCandidates) {
                long parentId = candidate.getParentId() == null ? DocConstants.ROOT_PARENT_ID : candidate.getParentId();
                childrenMap.computeIfAbsent(parentId, ignored -> new ArrayList<>()).add(candidate);
            }
        }

        List<BatchNodeEntry> batch = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        Deque<BatchNodeEntry> queue = new ArrayDeque<>();

        BatchNodeEntry rootEntry = new BatchNodeEntry(rootNode, 0);
        visited.add(rootNode.getId());
        queue.add(rootEntry);

        while (!queue.isEmpty()) {
            BatchNodeEntry current = queue.poll();
            batch.add(current);
            for (DocNode child : childrenMap.getOrDefault(current.node().getId(), List.of())) {
                if (child.getId() != null && visited.add(child.getId())) {
                    queue.add(new BatchNodeEntry(child, current.relativeDepth() + 1));
                }
            }
        }
        return batch;
    }

    private int countCascadeDescendants(Long rootId, Map<Long, List<DocNode>> childrenMap) {
        if (rootId == null || childrenMap.isEmpty()) {
            return 0;
        }
        Set<Long> visited = new HashSet<>();
        Deque<Long> queue = new ArrayDeque<>();
        visited.add(rootId);
        queue.add(rootId);

        int count = 0;
        while (!queue.isEmpty()) {
            Long currentId = queue.poll();
            for (DocNode child : childrenMap.getOrDefault(currentId, List.of())) {
                if (child.getId() != null && visited.add(child.getId())) {
                    count++;
                    queue.add(child.getId());
                }
            }
        }
        return count;
    }

    private String resolveCollisionFreeSlug(String originalSlug, Predicate<String> existsCheck) {
        String base = StrUtil.blankToDefault(StrUtil.trim(originalSlug), "item");
        if (!existsCheck.test(base)) {
            return base;
        }
        for (int attempt = 0; attempt < 10; attempt++) {
            String suffix = "-r" + IdUtil.fastSimpleUUID().substring(0, 6);
            int maxBaseLen = MAX_SLUG_LENGTH - suffix.length();
            String prefix = base.length() > maxBaseLen ? base.substring(0, maxBaseLen) : base;
            String candidate = prefix + suffix;
            if (!existsCheck.test(candidate)) {
                return candidate;
            }
        }
        String fallbackSuffix = "-r" + IdUtil.fastSimpleUUID().substring(0, 10);
        int maxBaseLen = MAX_SLUG_LENGTH - fallbackSuffix.length();
        String prefix = base.length() > maxBaseLen ? base.substring(0, maxBaseLen) : base;
        return prefix + fallbackSuffix;
    }

    private Long parseItemId(String rawItemId) {
        if (StrUtil.isBlank(rawItemId)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "条目 ID 不能为空");
        }
        try {
            long id = Long.parseLong(rawItemId.trim());
            if (id <= 0L) {
                throw new BizException(ErrorCode.BAD_REQUEST, "条目 ID 不合法");
            }
            return id;
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "条目 ID 格式不正确");
        }
    }

    private LocalDateTime toLocalDateTime(long epochMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZoneId.systemDefault());
    }

    private record BatchNodeEntry(DocNode node, int relativeDepth) {
    }
}
