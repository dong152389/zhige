package com.zhige.module.recycle.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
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

/**
 * 回收站业务服务，严格按 {@code DIRECT} 与同批次 {@code CASCADE} 语义管理列表展示、恢复及物理清除。
 */
@Service
@RequiredArgsConstructor
public class RecycleService {

    private static final int MAX_SLUG_LENGTH = 64;

    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;
    private final DocVersionMapper docVersionMapper;
    private final AfterCommitExecutor afterCommitExecutor;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 查询回收站中所有主动删除（{@code DIRECT}）的节点，并统计同批次连带删除的后代节点数量。
     *
     * @return 按删除时间倒序排列的回收站节点视图列表
     */
    public List<RecycleNodeVO> getRecycleNodes() {
        List<DocNode> directNodes = docNodeMapper.selectList(new LambdaQueryWrapperX<DocNode>()
                .eq(DocNode::getDeleteSource, DocConstants.DELETE_SOURCE_DIRECT)
                .gt(DocNode::getDeletedTs, 0L)
                .orderByDesc(DocNode::getDeletedTs)
                .orderByDesc(DocNode::getId));

        if (CollUtil.isEmpty(directNodes)) {
            return List.of();
        }

        // 仅加载 CASCADE 节点的轻量元数据，用于统计同批次连带删除的子节点数量
        List<DocNode> cascadeNodes = docNodeMapper.selectList(new LambdaQueryWrapperX<DocNode>()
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

    /**
     * 恢复指定主动删除节点及其同批次连带删除的子树；若原父节点不可用或超深度上限则回退至顶层，并在提交后刷新缓存与检索索引。
     *
     * @param request 回收站恢复请求参数
     * @throws BizException 当请求非法、节点不存在、非主动删除节点或 slug 冲突时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public void restoreNode(RecycleActionRequest request) {
        if (request == null) {
            throw new BizException(ErrorCodeConstants.RECYCLE_REQUEST_REQUIRED);
        }
        Long nodeId = parseItemId(request.getItemId());

        DocNode rootNode = docNodeMapper.selectById(nodeId);
        if (rootNode == null || rootNode.getDeletedTs() == null || rootNode.getDeletedTs() <= 0L) {
            throw new BizException(ErrorCodeConstants.RECYCLE_NODE_NOT_FOUND);
        }
        if (!DocConstants.DELETE_SOURCE_DIRECT.equals(rootNode.getDeleteSource())) {
            throw new BizException(ErrorCodeConstants.RECYCLE_RESTORE_DIRECT_ONLY);
        }

        long batchTs = rootNode.getDeletedTs();
        List<BatchNodeEntry> restoreBatch = collectSameBatchCascadeTree(rootNode, batchTs);
        int subtreeHeight = 0;
        for (BatchNodeEntry entry : restoreBatch) {
            if (entry.relativeDepth() > subtreeHeight) {
                subtreeHeight = entry.relativeDepth();
            }
        }

        List<DocNode> activeNodes = docNodeMapper.selectList(new LambdaQueryWrapperX<DocNode>()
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
            throw new BizException(ErrorCodeConstants.RECYCLE_SLUG_CONFLICT);
        }

        afterCommitExecutor.execute(() -> {
            eventPublisher.publishEvent(new TreeChangedEvent());
            for (Long docId : restoredPublishedDocIds) {
                eventPublisher.publishEvent(new NotePublishedEvent(docId));
            }
        });
    }

    /**
     * 彻底物理删除指定主动删除节点及其同批次连带子节点、关联正文和历史版本记录。
     *
     * @param rawItemId 待彻底删除的节点 ID 字符串
     * @throws BizException 当 ID 非法、节点不存在或非主动删除节点时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public void purgeNode(String rawItemId) {
        Long nodeId = parseItemId(rawItemId);
        DocNode rootNode = docNodeMapper.selectById(nodeId);
        if (rootNode == null || rootNode.getDeletedTs() == null || rootNode.getDeletedTs() <= 0L) {
            throw new BizException(ErrorCodeConstants.RECYCLE_NODE_NOT_FOUND);
        }
        if (!DocConstants.DELETE_SOURCE_DIRECT.equals(rootNode.getDeleteSource())) {
            throw new BizException(ErrorCodeConstants.RECYCLE_PURGE_DIRECT_ONLY);
        }

        List<BatchNodeEntry> batch = collectSameBatchCascadeTree(rootNode, rootNode.getDeletedTs());
        List<Long> targetIds = batch.stream().map(entry -> entry.node().getId()).toList();

        docVersionMapper.delete(new LambdaQueryWrapperX<DocVersion>().in(DocVersion::getDocId, targetIds));
        docContentMapper.delete(new LambdaQueryWrapperX<DocContent>().in(DocContent::getDocId, targetIds));
        docNodeMapper.delete(new LambdaQueryWrapperX<DocNode>().in(DocNode::getId, targetIds));
    }

    /**
     * 物理清理所有删除时间戳早于指定截止时间的回收站节点及其正文、历史版本数据。
     *
     * @param cutoffTs 过期截止时间戳（毫秒）
     * @return 实际彻底删除的节点数量
     */
    @Transactional(rollbackFor = Exception.class)
    public int purgeExpiredItems(long cutoffTs) {
        List<DocNode> expiredNodes = docNodeMapper.selectList(new LambdaQueryWrapperX<DocNode>()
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

        docVersionMapper.delete(new LambdaQueryWrapperX<DocVersion>().in(DocVersion::getDocId, expiredNodeIds));
        docContentMapper.delete(new LambdaQueryWrapperX<DocContent>().in(DocContent::getDocId, expiredNodeIds));
        docNodeMapper.delete(new LambdaQueryWrapperX<DocNode>().in(DocNode::getId, expiredNodeIds));
        return expiredNodeIds.size();
    }

    /**
     * 广度优先收集主动删除根节点及同批次（相同 {@code deletedTs} 且标记为 {@code CASCADE}）的子树节点。
     *
     * @param rootNode 主动删除的根节点
     * @param batchTs  删除批次时间戳（毫秒）
     * @return 包含根节点及其相对深度的同批次节点列表
     */
    private List<BatchNodeEntry> collectSameBatchCascadeTree(DocNode rootNode, long batchTs) {
        // 严格匹配相同的 deletedTs 与 CASCADE，确保绝不误触历史上 DIRECT 删除或其他批次的节点
        List<DocNode> cascadeCandidates = docNodeMapper.selectList(new LambdaQueryWrapperX<DocNode>()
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

    /**
     * 广度优先统计指定根节点在同批次连带删除映射中的后代节点总数。
     *
     * @param rootId      主动删除根节点 ID
     * @param childrenMap 同批次下按父节点 ID 分组的子节点映射
     * @return 连带删除的后代节点数量（不含根节点本身）
     */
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

    /**
     * 生成与当前活跃节点不冲突的节点 slug；若原标识已被占用则在最大长度限制内追加随机后缀。
     *
     * @param originalSlug 节点原始路径标识
     * @param existsCheck  判断候选 slug 是否已存在的断言函数
     * @return 无冲突的可用 slug
     */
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

    /**
     * 解析并校验字符串形式的回收站条目 ID 为正整数。
     *
     * @param rawItemId 原始条目 ID 字符串
     * @return 解析后的长整型节点 ID
     * @throws BizException 当 ID 为空、格式非法或非正数时抛出
     */
    private Long parseItemId(String rawItemId) {
        if (StrUtil.isBlank(rawItemId)) {
            throw new BizException(ErrorCodeConstants.RECYCLE_ITEM_ID_REQUIRED);
        }
        try {
            long id = Long.parseLong(rawItemId.trim());
            if (id <= 0L) {
                throw new BizException(ErrorCodeConstants.RECYCLE_ITEM_ID_INVALID);
            }
            return id;
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCodeConstants.RECYCLE_ITEM_ID_FORMAT_INVALID);
        }
    }

    /**
     * 将毫秒级时间戳转换为系统默认时区的 {@link LocalDateTime}。
     *
     * @param epochMillis 毫秒级 Unix 时间戳
     * @return 对应的本地日期时间对象
     */
    private LocalDateTime toLocalDateTime(long epochMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZoneId.systemDefault());
    }

    /**
     * 同批次恢复或清理操作中的节点及其相对根节点深度记录。
     *
     * @param node          节点实体
     * @param relativeDepth 相对于当前主动删除根节点的层级深度
     */
    private record BatchNodeEntry(DocNode node, int relativeDepth) {
    }
}
