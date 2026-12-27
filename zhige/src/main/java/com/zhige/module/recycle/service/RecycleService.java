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
import com.zhige.module.doc.event.BookTreeChangedEvent;
import com.zhige.module.doc.event.DocPublishedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.mapper.DocVersionMapper;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.entity.KbInteraction;
import com.zhige.module.kb.mapper.KbBookMapper;
import com.zhige.module.kb.mapper.KbInteractionMapper;
import com.zhige.module.recycle.constant.RecycleConstants;
import com.zhige.module.recycle.dto.RecycleActionRequest;
import com.zhige.module.recycle.vo.RecycleBinVO;
import com.zhige.module.recycle.vo.RecycleBookVO;
import com.zhige.module.recycle.vo.RecycleNodeVO;
import com.zhige.module.search.event.BookSearchSyncEvent;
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
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

@Service
@RequiredArgsConstructor
public class RecycleService {

    private static final int MAX_SLUG_LENGTH = 64;

    private final KbBookMapper kbBookMapper;
    private final KbInteractionMapper kbInteractionMapper;
    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;
    private final DocVersionMapper docVersionMapper;
    private final AfterCommitExecutor afterCommitExecutor;
    private final ApplicationEventPublisher eventPublisher;

    public RecycleBinVO getRecycleBin(Long userId) {
        List<KbBook> deletedBooks = kbBookMapper.selectList(new LambdaQueryWrapper<KbBook>()
                .eq(KbBook::getOwnerId, userId)
                .gt(KbBook::getDeletedTs, 0L)
                .orderByDesc(KbBook::getDeletedTs)
                .orderByDesc(KbBook::getId));

        List<RecycleBookVO> bookVOs = new ArrayList<>();
        if (CollUtil.isNotEmpty(deletedBooks)) {
            for (KbBook book : deletedBooks) {
                long deletedTs = book.getDeletedTs() == null ? 0L : book.getDeletedTs();
                bookVOs.add(RecycleBookVO.builder()
                        .id(String.valueOf(book.getId()))
                        .slug(book.getSlug())
                        .name(book.getName())
                        .description(StrUtil.nullToEmpty(book.getDescription()))
                        .visibility(book.getVisibility())
                        .deletedAt(toLocalDateTime(deletedTs))
                        .expiresAt(toLocalDateTime(deletedTs + RecycleConstants.RETENTION_MILLIS))
                        .build());
            }
        }

        List<KbBook> activeBooks = kbBookMapper.selectList(new LambdaQueryWrapper<KbBook>()
                .select(KbBook::getId, KbBook::getName)
                .eq(KbBook::getOwnerId, userId)
                .eq(KbBook::getDeletedTs, 0L));
        if (CollUtil.isEmpty(activeBooks)) {
            return RecycleBinVO.builder()
                    .books(bookVOs)
                    .nodes(List.of())
                    .build();
        }

        Map<Long, String> activeBookNameMap = new HashMap<>(activeBooks.size());
        List<Long> activeBookIds = new ArrayList<>(activeBooks.size());
        for (KbBook activeBook : activeBooks) {
            if (activeBook.getId() != null) {
                activeBookIds.add(activeBook.getId());
                activeBookNameMap.put(activeBook.getId(), StrUtil.nullToEmpty(activeBook.getName()));
            }
        }

        List<DocNode> directNodes = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .in(DocNode::getBookId, activeBookIds)
                .eq(DocNode::getDeleteSource, DocConstants.DELETE_SOURCE_DIRECT)
                .gt(DocNode::getDeletedTs, 0L)
                .orderByDesc(DocNode::getDeletedTs)
                .orderByDesc(DocNode::getId));

        if (CollUtil.isEmpty(directNodes)) {
            return RecycleBinVO.builder()
                    .books(bookVOs)
                    .nodes(List.of())
                    .build();
        }

        // Load only lightweight tree metadata for CASCADE nodes to compute same-batch descendant counts.
        List<DocNode> cascadeNodes = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .select(DocNode::getId, DocNode::getBookId, DocNode::getParentId, DocNode::getDeletedTs)
                .in(DocNode::getBookId, activeBookIds)
                .eq(DocNode::getDeleteSource, DocConstants.DELETE_SOURCE_CASCADE)
                .gt(DocNode::getDeletedTs, 0L));

        Map<BatchKey, Map<Long, List<DocNode>>> cascadeChildrenByBatch = new HashMap<>();
        if (CollUtil.isNotEmpty(cascadeNodes)) {
            for (DocNode cascade : cascadeNodes) {
                if (cascade.getBookId() == null || cascade.getDeletedTs() == null) {
                    continue;
                }
                BatchKey key = new BatchKey(cascade.getBookId(), cascade.getDeletedTs());
                long parentId = cascade.getParentId() == null ? DocConstants.ROOT_PARENT_ID : cascade.getParentId();
                cascadeChildrenByBatch
                        .computeIfAbsent(key, ignored -> new HashMap<>())
                        .computeIfAbsent(parentId, ignored -> new ArrayList<>())
                        .add(cascade);
            }
        }

        List<RecycleNodeVO> nodeVOs = new ArrayList<>(directNodes.size());
        for (DocNode direct : directNodes) {
            long deletedTs = direct.getDeletedTs() == null ? 0L : direct.getDeletedTs();
            BatchKey batchKey = new BatchKey(direct.getBookId(), deletedTs);
            Map<Long, List<DocNode>> childrenMap = cascadeChildrenByBatch.getOrDefault(batchKey, Map.of());
            int childCount = countCascadeDescendants(direct.getId(), childrenMap);

            nodeVOs.add(RecycleNodeVO.builder()
                    .id(String.valueOf(direct.getId()))
                    .bookId(String.valueOf(direct.getBookId()))
                    .bookName(activeBookNameMap.getOrDefault(direct.getBookId(), ""))
                    .nodeType(direct.getNodeType())
                    .title(direct.getTitle())
                    .slug(direct.getSlug())
                    .childCount(childCount)
                    .deletedAt(toLocalDateTime(deletedTs))
                    .expiresAt(toLocalDateTime(deletedTs + RecycleConstants.RETENTION_MILLIS))
                    .build());
        }

        return RecycleBinVO.builder()
                .books(bookVOs)
                .nodes(nodeVOs)
                .build();
    }

    @Transactional(rollbackFor = Exception.class)
    public void restore(Long userId, RecycleActionRequest request) {
        if (request == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请求参数不能为空");
        }
        String itemType = normalizeItemType(request.getItemType());
        Long itemId = parseItemId(request.getItemId());

        if (RecycleConstants.ITEM_TYPE_BOOK.equals(itemType)) {
            restoreBook(userId, itemId);
        } else {
            restoreNode(userId, itemId);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void purge(Long userId, String rawItemType, String rawItemId) {
        String itemType = normalizeItemType(rawItemType);
        Long itemId = parseItemId(rawItemId);

        if (RecycleConstants.ITEM_TYPE_BOOK.equals(itemType)) {
            purgeBook(userId, itemId);
        } else {
            purgeNode(userId, itemId);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public int purgeExpiredItems(long cutoffTs) {
        int purgedCount = 0;

        List<KbBook> expiredBooks = kbBookMapper.selectList(new LambdaQueryWrapper<KbBook>()
                .select(KbBook::getId)
                .gt(KbBook::getDeletedTs, 0L)
                .lt(KbBook::getDeletedTs, cutoffTs));

        Set<Long> purgedBookIds = new HashSet<>();
        if (CollUtil.isNotEmpty(expiredBooks)) {
            for (KbBook book : expiredBooks) {
                if (book.getId() != null) {
                    purgedBookIds.add(book.getId());
                }
            }
        }

        if (!purgedBookIds.isEmpty()) {
            docVersionMapper.delete(new LambdaQueryWrapper<DocVersion>().in(DocVersion::getBookId, purgedBookIds));
            docContentMapper.delete(new LambdaQueryWrapper<DocContent>().in(DocContent::getBookId, purgedBookIds));
            docNodeMapper.delete(new LambdaQueryWrapper<DocNode>().in(DocNode::getBookId, purgedBookIds));
            kbInteractionMapper.delete(new LambdaQueryWrapper<KbInteraction>().in(KbInteraction::getBookId, purgedBookIds));
            kbBookMapper.delete(new LambdaQueryWrapper<KbBook>().in(KbBook::getId, purgedBookIds));
            purgedCount += purgedBookIds.size();
        }

        List<DocNode> expiredNodes = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .select(DocNode::getId, DocNode::getBookId)
                .gt(DocNode::getDeletedTs, 0L)
                .lt(DocNode::getDeletedTs, cutoffTs));

        List<Long> expiredNodeIds = new ArrayList<>();
        if (CollUtil.isNotEmpty(expiredNodes)) {
            for (DocNode node : expiredNodes) {
                if (node.getId() != null && !purgedBookIds.contains(node.getBookId())) {
                    expiredNodeIds.add(node.getId());
                }
            }
        }

        if (!expiredNodeIds.isEmpty()) {
            docVersionMapper.delete(new LambdaQueryWrapper<DocVersion>().in(DocVersion::getDocId, expiredNodeIds));
            docContentMapper.delete(new LambdaQueryWrapper<DocContent>().in(DocContent::getDocId, expiredNodeIds));
            docNodeMapper.delete(new LambdaQueryWrapper<DocNode>().in(DocNode::getId, expiredNodeIds));
            purgedCount += expiredNodeIds.size();
        }

        return purgedCount;
    }

    private void restoreBook(Long userId, Long bookId) {
        KbBook book = kbBookMapper.selectById(bookId);
        if (book == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在");
        }
        if (!Objects.equals(userId, book.getOwnerId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作该知识库");
        }
        if (book.getDeletedTs() == null || book.getDeletedTs() <= 0L) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该知识库不在回收站中");
        }

        String restoredSlug = resolveCollisionFreeSlug(
                book.getSlug(),
                candidate -> activeBookSlugExists(userId, candidate)
        );

        try {
            // Do NOT touch any deleted doc_node rows so historically deleted docs remain in recycle bin.
            kbBookMapper.update(null, new LambdaUpdateWrapper<KbBook>()
                    .eq(KbBook::getId, bookId)
                    .gt(KbBook::getDeletedTs, 0L)
                    .set(KbBook::getDeletedTs, 0L)
                    .set(KbBook::getSlug, restoredSlug));
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "知识库路径标识冲突，请重试");
        }

        afterCommitExecutor.execute(() -> {
            eventPublisher.publishEvent(new BookTreeChangedEvent(bookId));
            eventPublisher.publishEvent(new BookSearchSyncEvent(bookId, false));
        });
    }

    private void restoreNode(Long userId, Long nodeId) {
        DocNode rootNode = docNodeMapper.selectById(nodeId);
        if (rootNode == null || rootNode.getDeletedTs() == null || rootNode.getDeletedTs() <= 0L) {
            throw new BizException(ErrorCode.NOT_FOUND, "回收站中未找到该节点");
        }
        if (!DocConstants.DELETE_SOURCE_DIRECT.equals(rootNode.getDeleteSource())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "只能恢复主动删除的节点");
        }

        Long bookId = rootNode.getBookId();
        KbBook book = kbBookMapper.selectById(bookId);
        if (book == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "所属知识库不存在");
        }
        if (!Objects.equals(userId, book.getOwnerId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作该知识库");
        }
        if (book.getDeletedTs() == null || book.getDeletedTs() > 0L) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请先恢复所属知识库");
        }

        long batchTs = rootNode.getDeletedTs();
        List<BatchNodeEntry> restoreBatch = collectSameBatchCascadeTree(rootNode, bookId, batchTs);
        int subtreeHeight = 0;
        for (BatchNodeEntry entry : restoreBatch) {
            if (entry.relativeDepth() > subtreeHeight) {
                subtreeHeight = entry.relativeDepth();
            }
        }

        List<DocNode> activeNodes = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getBookId, bookId)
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
                        .eq(DocNode::getBookId, bookId)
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
            eventPublisher.publishEvent(new BookTreeChangedEvent(bookId));
            for (Long docId : restoredPublishedDocIds) {
                eventPublisher.publishEvent(new DocPublishedEvent(bookId, docId));
            }
        });
    }

    private void purgeBook(Long userId, Long bookId) {
        KbBook book = kbBookMapper.selectById(bookId);
        if (book == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在");
        }
        if (!Objects.equals(userId, book.getOwnerId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作该知识库");
        }
        if (book.getDeletedTs() == null || book.getDeletedTs() <= 0L) {
            throw new BizException(ErrorCode.BAD_REQUEST, "只能彻底删除回收站中的知识库");
        }

        docVersionMapper.delete(new LambdaQueryWrapper<DocVersion>().eq(DocVersion::getBookId, bookId));
        docContentMapper.delete(new LambdaQueryWrapper<DocContent>().eq(DocContent::getBookId, bookId));
        docNodeMapper.delete(new LambdaQueryWrapper<DocNode>().eq(DocNode::getBookId, bookId));
        kbInteractionMapper.delete(new LambdaQueryWrapper<KbInteraction>().eq(KbInteraction::getBookId, bookId));
        kbBookMapper.deleteById(bookId);
    }

    private void purgeNode(Long userId, Long nodeId) {
        DocNode rootNode = docNodeMapper.selectById(nodeId);
        if (rootNode == null || rootNode.getDeletedTs() == null || rootNode.getDeletedTs() <= 0L) {
            throw new BizException(ErrorCode.NOT_FOUND, "回收站中未找到该节点");
        }
        if (!DocConstants.DELETE_SOURCE_DIRECT.equals(rootNode.getDeleteSource())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "只能彻底删除主动删除的节点");
        }

        Long bookId = rootNode.getBookId();
        KbBook book = kbBookMapper.selectById(bookId);
        if (book == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "所属知识库不存在");
        }
        if (!Objects.equals(userId, book.getOwnerId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作该知识库");
        }

        List<BatchNodeEntry> batch = collectSameBatchCascadeTree(rootNode, bookId, rootNode.getDeletedTs());
        List<Long> targetIds = batch.stream().map(entry -> entry.node().getId()).toList();

        docVersionMapper.delete(new LambdaQueryWrapper<DocVersion>().in(DocVersion::getDocId, targetIds));
        docContentMapper.delete(new LambdaQueryWrapper<DocContent>().in(DocContent::getDocId, targetIds));
        docNodeMapper.delete(new LambdaQueryWrapper<DocNode>().in(DocNode::getId, targetIds));
    }

    private List<BatchNodeEntry> collectSameBatchCascadeTree(DocNode rootNode, Long bookId, long batchTs) {
        // Query strictly same bookId + same deletedTs + CASCADE so DIRECT or other-batch rows are NEVER included.
        List<DocNode> cascadeCandidates = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getBookId, bookId)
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

    private boolean activeBookSlugExists(Long ownerId, String slug) {
        Long count = kbBookMapper.selectCount(new LambdaQueryWrapper<KbBook>()
                .eq(KbBook::getOwnerId, ownerId)
                .eq(KbBook::getSlug, slug)
                .eq(KbBook::getDeletedTs, 0L));
        return count != null && count > 0;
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

    private String normalizeItemType(String rawItemType) {
        if (StrUtil.isBlank(rawItemType)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "条目类型不能为空");
        }
        String normalized = rawItemType.trim().toUpperCase(Locale.ROOT);
        if (!RecycleConstants.ITEM_TYPE_BOOK.equals(normalized)
                && !RecycleConstants.ITEM_TYPE_NODE.equals(normalized)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "itemType 只能为 BOOK 或 NODE");
        }
        return normalized;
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

    private record BatchKey(Long bookId, Long deletedTs) {
    }

    private record BatchNodeEntry(DocNode node, int relativeDepth) {
    }
}
