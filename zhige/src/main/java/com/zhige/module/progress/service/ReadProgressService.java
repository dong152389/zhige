package com.zhige.module.progress.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.progress.dto.UpsertReadProgressRequest;
import com.zhige.module.progress.entity.UserReadProgress;
import com.zhige.module.progress.mapper.UserReadProgressMapper;
import com.zhige.module.progress.vo.ReadProgressItemVO;
import com.zhige.module.progress.vo.ReadProgressSummaryVO;
import com.zhige.module.progress.vo.SectionProgressVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 阅读进度业务服务，负责记录单篇阅读百分比与锚点，并按冷热分离原则汇总全局及栏目阅读进度。
 */
@Service
@RequiredArgsConstructor
public class ReadProgressService {

    static final int COMPLETED_THRESHOLD_PERCENT = 90;
    static final int MAX_RECENT_READS = 4;
    static final int MAX_SECTION_PROGRESS = 3;
    static final Duration READ_COUNT_COOLDOWN = Duration.ofMinutes(5);

    private static final Comparator<DocNode> NODE_ORDER = Comparator
            .comparingInt((DocNode n) -> n.getSortOrder() == null ? 0 : n.getSortOrder())
            .thenComparingLong(n -> n.getId() == null ? 0L : n.getId());

    private static final Comparator<UserReadProgress> RECENT_PROGRESS_ORDER = Comparator
            .comparing(UserReadProgress::getLastReadAt, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(p -> p.getId() == null ? 0L : p.getId(), Comparator.reverseOrder());

    private final UserReadProgressMapper userReadProgressMapper;
    private final DocNodeMapper docNodeMapper;

    /**
     * 新增或合并更新指定用户对某篇文档的阅读进度；阅读百分比取历史最大值，阅读次数在冷却时间后递增。
     *
     * @param userId 用户 ID
     * @param docId  文档节点 ID
     * @param req    阅读进度上报参数
     * @return 保存后的单篇阅读进度项视图对象
     * @throws BizException 当未登录、文档不存在或参数越界时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public ReadProgressItemVO upsertProgress(Long userId, Long docId, UpsertReadProgressRequest req) {
        if (userId == null) {
            throw new BizException(ErrorCodeConstants.UNAUTHORIZED);
        }
        if (docId == null) {
            throw new BizException(ErrorCodeConstants.DOC_NOT_FOUND);
        }
        if (req == null || req.getProgressPercent() == null
                || req.getProgressPercent() < 0 || req.getProgressPercent() > 100) {
            throw new BizException(ErrorCodeConstants.READ_PROGRESS_PERCENT_INVALID);
        }

        String trimmedHeading = req.getLastHeadingId() == null ? "" : req.getLastHeadingId().trim();
        if (trimmedHeading.length() > 128) {
            throw new BizException(ErrorCodeConstants.READ_PROGRESS_HEADING_ID_TOO_LONG);
        }

        DocNode docNode = docNodeMapper.selectOne(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getId, docId)
                .eq(DocNode::getDeletedTs, 0L)
                .last("LIMIT 1"));
        if (docNode == null || !DocConstants.NODE_TYPE_DOC.equals(docNode.getNodeType())) {
            throw new BizException(ErrorCodeConstants.DOC_NOT_FOUND);
        }

        UserReadProgress existing = userReadProgressMapper.selectOne(new LambdaQueryWrapper<UserReadProgress>()
                .eq(UserReadProgress::getUserId, userId)
                .eq(UserReadProgress::getDocId, docId)
                .last("LIMIT 1"));

        LocalDateTime now = LocalDateTime.now();
        UserReadProgress saved;
        if (existing == null) {
            saved = UserReadProgress.builder()
                    .userId(userId)
                    .docId(docId)
                    .progressPercent(req.getProgressPercent())
                    .lastHeadingId(trimmedHeading)
                    .readCount(1)
                    .lastReadAt(now)
                    .build();
            userReadProgressMapper.insert(saved);
        } else {
            int existingPercent = existing.getProgressPercent() == null ? 0 : existing.getProgressPercent();
            int mergedPercent = Math.max(existingPercent, req.getProgressPercent());
            String mergedHeading = StrUtil.isNotBlank(trimmedHeading)
                    ? trimmedHeading
                    : StrUtil.nullToEmpty(existing.getLastHeadingId());
            int existingReadCount = existing.getReadCount() == null ? 0 : existing.getReadCount();
            boolean cooldownElapsed = existing.getLastReadAt() == null
                    || existing.getLastReadAt().isBefore(now.minus(READ_COUNT_COOLDOWN));
            int mergedReadCount = cooldownElapsed
                    ? Math.max(existingReadCount, 0) + 1
                    : Math.max(existingReadCount, 1);

            existing.setProgressPercent(mergedPercent);
            existing.setLastHeadingId(mergedHeading);
            existing.setReadCount(mergedReadCount);
            existing.setLastReadAt(now);
            userReadProgressMapper.updateById(existing);
            saved = existing;
        }

        String sectionTitle = resolveSectionTitle(docNode);
        return toItemVO(saved, docNode, sectionTitle);
    }

    /**
     * 计算冷热分离的阅读进度摘要：仅查询 {@code doc_node} 与 {@code user_read_progress}，不关联正文表。
     *
     * @param userId 用户 ID
     * @return 阅读统计摘要、最近阅读列表与顶层栏目进度列表
     * @throws BizException 当用户未登录时抛出
     */
    public ReadProgressSummaryVO getSummary(Long userId) {
        if (userId == null) {
            throw new BizException(ErrorCodeConstants.UNAUTHORIZED);
        }

        List<DocNode> activeNodes = loadAllActiveNodes();
        Map<Long, DocNode> nodeById = new HashMap<>(activeNodes.size());
        Map<Long, List<DocNode>> childrenByParent = new HashMap<>();
        int totalDocCount = 0;

        for (DocNode node : activeNodes) {
            if (node.getId() == null) {
                continue;
            }
            nodeById.put(node.getId(), node);
            long parentId = node.getParentId() == null ? DocConstants.ROOT_PARENT_ID : node.getParentId();
            childrenByParent.computeIfAbsent(parentId, ignored -> new ArrayList<>()).add(node);
            if (DocConstants.NODE_TYPE_DOC.equals(node.getNodeType()) && Boolean.TRUE.equals(node.getIsPublished())) {
                totalDocCount++;
            }
        }
        for (List<DocNode> children : childrenByParent.values()) {
            children.sort(NODE_ORDER);
        }

        List<UserReadProgress> rawProgressList = userReadProgressMapper.selectList(
                new LambdaQueryWrapper<UserReadProgress>()
                        .eq(UserReadProgress::getUserId, userId)
                        .orderByDesc(UserReadProgress::getLastReadAt)
                        .orderByDesc(UserReadProgress::getId));

        List<UserReadProgress> sortedProgress = new ArrayList<>();
        if (CollUtil.isNotEmpty(rawProgressList)) {
            sortedProgress.addAll(rawProgressList);
            sortedProgress.sort(RECENT_PROGRESS_ORDER);
        }

        Map<Long, UserReadProgress> progressByDocId = new HashMap<>(sortedProgress.size());
        int readDocCount = 0;
        int completedDocCount = 0;
        List<ReadProgressItemVO> recentReads = new ArrayList<>(MAX_RECENT_READS);

        for (UserReadProgress progress : sortedProgress) {
            if (progress == null || progress.getDocId() == null) {
                continue;
            }
            DocNode docNode = nodeById.get(progress.getDocId());
            if (docNode == null || !DocConstants.NODE_TYPE_DOC.equals(docNode.getNodeType())) {
                continue;
            }
            if (progressByDocId.putIfAbsent(progress.getDocId(), progress) != null) {
                continue;
            }

            readDocCount++;
            int percent = clampPercent(progress.getProgressPercent());
            if (percent >= COMPLETED_THRESHOLD_PERCENT) {
                completedDocCount++;
            }

            if (recentReads.size() < MAX_RECENT_READS) {
                DocNode rootAncestor = findRootAncestor(docNode, nodeById);
                String sectionTitle = (rootAncestor != null && !rootAncestor.getId().equals(docNode.getId()))
                        ? StrUtil.nullToEmpty(rootAncestor.getTitle())
                        : "";
                recentReads.add(toItemVO(progress, docNode, sectionTitle));
            }
        }

        int overallPercent = totalDocCount == 0
                ? 0
                : (int) Math.min(100, Math.round(readDocCount * 100.0 / totalDocCount));

        List<SectionProgressVO> sectionProgress = buildSectionProgress(childrenByParent, progressByDocId);

        return ReadProgressSummaryVO.builder()
                .readDocCount(readDocCount)
                .completedDocCount(completedDocCount)
                .totalDocCount(totalDocCount)
                .overallPercent(overallPercent)
                .recentReads(recentReads)
                .sectionProgress(sectionProgress)
                .build();
    }

    /**
     * 构建顶层分组栏目的阅读进度列表，按最近阅读时间倒序截取前 {@link #MAX_SECTION_PROGRESS} 个。
     *
     * @param childrenByParent 按父节点 ID 分组且已排序的子节点映射
     * @param progressByDocId  按文档 ID 索引的用户阅读进度映射
     * @return 顶层栏目阅读进度视图列表
     */
    private List<SectionProgressVO> buildSectionProgress(
            Map<Long, List<DocNode>> childrenByParent,
            Map<Long, UserReadProgress> progressByDocId
    ) {
        List<DocNode> roots = childrenByParent.getOrDefault(DocConstants.ROOT_PARENT_ID, List.of());
        if (roots.isEmpty() || progressByDocId.isEmpty()) {
            return List.of();
        }

        List<SectionProgressCandidate> candidates = new ArrayList<>();
        for (DocNode root : roots) {
            if (!DocConstants.NODE_TYPE_GROUP.equals(root.getNodeType())) {
                continue;
            }
            List<DocNode> publishedDocs = new ArrayList<>();
            collectPublishedDocs(root, childrenByParent, new HashSet<>(), publishedDocs);
            if (publishedDocs.isEmpty()) {
                continue;
            }

            int sectionReadCount = 0;
            LocalDateTime latestReadAt = null;
            for (DocNode doc : publishedDocs) {
                UserReadProgress progress = progressByDocId.get(doc.getId());
                if (progress == null) {
                    continue;
                }
                sectionReadCount++;
                LocalDateTime readAt = progress.getLastReadAt();
                if (readAt != null && (latestReadAt == null || readAt.isAfter(latestReadAt))) {
                    latestReadAt = readAt;
                }
            }
            if (sectionReadCount == 0) {
                continue;
            }

            int totalCount = publishedDocs.size();
            int percent = (int) Math.min(100, Math.round(sectionReadCount * 100.0 / totalCount));
            SectionProgressVO vo = SectionProgressVO.builder()
                    .sectionId(String.valueOf(root.getId()))
                    .sectionTitle(StrUtil.nullToEmpty(root.getTitle()))
                    .firstDocSlug(StrUtil.nullToEmpty(publishedDocs.getFirst().getSlug()))
                    .readCount(sectionReadCount)
                    .totalCount(totalCount)
                    .percent(percent)
                    .build();
            candidates.add(new SectionProgressCandidate(vo, latestReadAt, root.getId()));
        }

        candidates.sort(Comparator
                .comparing(SectionProgressCandidate::latestReadAt, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparingLong(SectionProgressCandidate::sectionId));

        int limit = Math.min(MAX_SECTION_PROGRESS, candidates.size());
        List<SectionProgressVO> result = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            result.add(candidates.get(i).vo());
        }
        return result;
    }

    /**
     * 深度优先收集指定节点子树下的所有已发布文档节点。
     *
     * @param current          当前遍历的节点
     * @param childrenByParent 按父节点 ID 分组的子节点映射
     * @param visiting         已访问节点 ID 集合，用于防止异常环路导致死循环
     * @param out              收集已发布文档的输出列表
     */
    private void collectPublishedDocs(
            DocNode current,
            Map<Long, List<DocNode>> childrenByParent,
            Set<Long> visiting,
            List<DocNode> out
    ) {
        if (current == null || current.getId() == null || !visiting.add(current.getId())) {
            return;
        }
        if (DocConstants.NODE_TYPE_DOC.equals(current.getNodeType()) && Boolean.TRUE.equals(current.getIsPublished())) {
            out.add(current);
        }
        for (DocNode child : childrenByParent.getOrDefault(current.getId(), List.of())) {
            collectPublishedDocs(child, childrenByParent, visiting, out);
        }
    }

    /**
     * 解析指定文档所属顶层栏目的标题；若文档直接位于根层级则返回空字符串。
     *
     * @param docNode 文档节点实体
     * @return 顶层祖先节点标题，无顶层栏目时返回空字符串
     */
    private String resolveSectionTitle(DocNode docNode) {
        long parentId = docNode.getParentId() == null ? DocConstants.ROOT_PARENT_ID : docNode.getParentId();
        if (parentId == DocConstants.ROOT_PARENT_ID) {
            return "";
        }
        List<DocNode> activeNodes = loadAllActiveNodes();
        if (activeNodes.isEmpty()) {
            return "";
        }
        Map<Long, DocNode> nodeById = new HashMap<>(activeNodes.size());
        for (DocNode node : activeNodes) {
            if (node.getId() != null) {
                nodeById.put(node.getId(), node);
            }
        }
        DocNode rootAncestor = findRootAncestor(docNode, nodeById);
        if (rootAncestor == null || rootAncestor.getId().equals(docNode.getId())) {
            return "";
        }
        return StrUtil.nullToEmpty(rootAncestor.getTitle());
    }

    /**
     * 沿父节点指针向上回溯查找节点所属的顶层根节点，并使用 visited 集合避免环路死循环。
     *
     * @param node     起始节点
     * @param nodeById 节点 ID 到实体的映射
     * @return 顶层祖先节点，若父节点缺失则返回当前可达最高节点
     */
    private DocNode findRootAncestor(DocNode node, Map<Long, DocNode> nodeById) {
        DocNode current = node;
        Set<Long> visited = new HashSet<>();
        while (current != null && visited.add(current.getId())) {
            long parentId = current.getParentId() == null ? DocConstants.ROOT_PARENT_ID : current.getParentId();
            if (parentId == DocConstants.ROOT_PARENT_ID) {
                return current;
            }
            DocNode parent = nodeById.get(parentId);
            if (parent == null) {
                return current;
            }
            current = parent;
        }
        return current;
    }

    /**
     * 加载所有未删除的 {@code doc_node} 元数据并按排序值与 ID 升序返回。
     *
     * @return 活跃目录节点列表，无数据时返回空列表
     */
    private List<DocNode> loadAllActiveNodes() {
        List<DocNode> nodes = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getDeletedTs, 0L)
                .orderByAsc(DocNode::getSortOrder)
                .orderByAsc(DocNode::getId));
        return CollUtil.isEmpty(nodes) ? List.of() : nodes;
    }

    /**
     * 将阅读进度实体与对应文档元数据组装为视图对象。
     *
     * @param progress     阅读进度实体
     * @param docNode      文档节点实体
     * @param sectionTitle 所属顶层栏目标题
     * @return 单篇阅读进度视图对象
     */
    private ReadProgressItemVO toItemVO(UserReadProgress progress, DocNode docNode, String sectionTitle) {
        return ReadProgressItemVO.builder()
                .docId(String.valueOf(docNode.getId()))
                .slug(StrUtil.nullToEmpty(docNode.getSlug()))
                .title(StrUtil.nullToEmpty(docNode.getTitle()))
                .sectionTitle(StrUtil.nullToEmpty(sectionTitle))
                .progressPercent(clampPercent(progress.getProgressPercent()))
                .lastHeadingId(StrUtil.nullToEmpty(progress.getLastHeadingId()))
                .readCount(progress.getReadCount() == null ? 1 : progress.getReadCount())
                .lastReadAt(progress.getLastReadAt())
                .build();
    }

    /**
     * 将阅读百分比裁剪到 {@code [0, 100]} 区间内，空值视为 0。
     *
     * @param value 原始进度百分比
     * @return 规范化后的进度百分比
     */
    private static int clampPercent(Integer value) {
        if (value == null) {
            return 0;
        }
        return Math.min(100, Math.max(0, value));
    }

    /**
     * 用于栏目进度排序的内部候选记录。
     *
     * @param vo           栏目阅读进度视图对象
     * @param latestReadAt 该栏目下最近一次阅读时间
     * @param sectionId    栏目节点 ID（时间相同时作为次级排序键）
     */
    private record SectionProgressCandidate(SectionProgressVO vo, LocalDateTime latestReadAt, long sectionId) {
    }
}
