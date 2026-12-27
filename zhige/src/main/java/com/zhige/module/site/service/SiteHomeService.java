package com.zhige.module.site.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.service.NoteReaderService;
import com.zhige.module.doc.vo.NoteTreeNodeVO;
import com.zhige.module.site.vo.HomeCategoryVO;
import com.zhige.module.site.vo.HomeVO;
import com.zhige.module.site.vo.RecentDocVO;
import com.zhige.module.site.vo.SiteInfoVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SiteHomeService {

    static final int MAX_RECENT_DOCS = 12;

    private static final Comparator<RecentCandidate> RECENT_ORDER = Comparator
            .comparing((RecentCandidate c) -> c.node().getLastPublishedAt(),
                    Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(c -> parseLongSafe(c.node().getId()), Comparator.reverseOrder());

    private final SiteConfigService siteConfigService;
    private final NoteReaderService noteReaderService;

    /**
     * Cold/hot separated home aggregation: reads only doc_node (never JOINs doc_content).
     */
    public HomeVO getHome(boolean authenticated) {
        SiteInfoVO site = siteConfigService.getSiteInfo();
        List<DocNode> activeNodes = noteReaderService.loadAllActiveNodes();
        Map<Long, DocNode> nodeById = new HashMap<>(activeNodes.size());
        for (DocNode node : activeNodes) {
            if (node.getId() != null) {
                nodeById.put(node.getId(), node);
            }
        }

        List<NoteTreeNodeVO> visibleTree = noteReaderService.buildVisibleTree(activeNodes, authenticated);
        String firstDocSlug = findFirstReadableDocSlug(visibleTree);

        List<HomeCategoryVO> topCategories = new ArrayList<>();
        for (NoteTreeNodeVO root : visibleTree) {
            if (!"0".equals(root.getParentId())) {
                continue;
            }
            if (!DocConstants.NODE_TYPE_GROUP.equals(root.getNodeType())
                    && !DocConstants.NODE_TYPE_DOC.equals(root.getNodeType())) {
                continue;
            }
            int docCount = countPublishedDocs(root);
            if (docCount <= 0) {
                continue;
            }
            topCategories.add(HomeCategoryVO.builder()
                    .id(root.getId())
                    .title(root.getTitle())
                    .slug(root.getSlug())
                    .nodeType(root.getNodeType())
                    .docCount(docCount)
                    .firstDocSlug(findFirstPublishedDocSlug(root))
                    .build());
        }

        List<RecentCandidate> publishedCandidates = new ArrayList<>();
        collectPublishedCandidates(visibleTree, List.of(), nodeById, publishedCandidates);
        int totalPublishedDocs = publishedCandidates.size();

        publishedCandidates.sort(RECENT_ORDER);
        int recentLimit = Math.min(MAX_RECENT_DOCS, publishedCandidates.size());
        List<RecentDocVO> recentDocs = new ArrayList<>(recentLimit);
        for (int i = 0; i < recentLimit; i++) {
            RecentCandidate candidate = publishedCandidates.get(i);
            NoteTreeNodeVO treeNode = candidate.node();
            DocNode entity = candidate.entity();
            LocalDateTime lastPublishedAt = treeNode.getLastPublishedAt();
            LocalDateTime updatedAt = treeNode.getUpdatedAt();
            recentDocs.add(RecentDocVO.builder()
                    .id(treeNode.getId())
                    .slug(treeNode.getSlug())
                    .title(treeNode.getTitle())
                    .excerpt(entity == null ? "" : StrUtil.nullToEmpty(entity.getExcerpt()))
                    .visibility(treeNode.getVisibility())
                    .parentPath(candidate.parentPath())
                    .wordCount(treeNode.getWordCount())
                    .lastPublishedAt(lastPublishedAt)
                    .updatedAt(updatedAt)
                    .build());
        }

        return HomeVO.builder()
                .site(site)
                .firstDocSlug(firstDocSlug)
                .totalPublishedDocs(totalPublishedDocs)
                .topCategories(topCategories)
                .recentDocs(recentDocs)
                .build();
    }

    private String findFirstReadableDocSlug(List<NoteTreeNodeVO> nodes) {
        if (CollUtil.isEmpty(nodes)) {
            return null;
        }
        for (NoteTreeNodeVO node : nodes) {
            if (DocConstants.NODE_TYPE_DOC.equals(node.getNodeType()) && node.isReadable()) {
                return node.getSlug();
            }
            String childSlug = findFirstReadableDocSlug(node.getChildren());
            if (childSlug != null) {
                return childSlug;
            }
        }
        return null;
    }

    private String findFirstPublishedDocSlug(NoteTreeNodeVO node) {
        if (node == null) {
            return null;
        }
        if (DocConstants.NODE_TYPE_DOC.equals(node.getNodeType()) && node.isPublished()) {
            return node.getSlug();
        }
        if (CollUtil.isNotEmpty(node.getChildren())) {
            for (NoteTreeNodeVO child : node.getChildren()) {
                String found = findFirstPublishedDocSlug(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private int countPublishedDocs(NoteTreeNodeVO node) {
        if (node == null) {
            return 0;
        }
        int count = (DocConstants.NODE_TYPE_DOC.equals(node.getNodeType()) && node.isPublished()) ? 1 : 0;
        if (CollUtil.isNotEmpty(node.getChildren())) {
            for (NoteTreeNodeVO child : node.getChildren()) {
                count += countPublishedDocs(child);
            }
        }
        return count;
    }

    private void collectPublishedCandidates(
            List<NoteTreeNodeVO> nodes,
            List<String> ancestors,
            Map<Long, DocNode> nodeById,
            List<RecentCandidate> out
    ) {
        if (CollUtil.isEmpty(nodes)) {
            return;
        }
        for (NoteTreeNodeVO node : nodes) {
            if (DocConstants.NODE_TYPE_DOC.equals(node.getNodeType()) && node.isPublished()) {
                Long id = parseLongSafe(node.getId());
                out.add(new RecentCandidate(node, nodeById.get(id), ancestors));
            }
            if (CollUtil.isNotEmpty(node.getChildren())) {
                List<String> nextAncestors = new ArrayList<>(ancestors.size() + 1);
                nextAncestors.addAll(ancestors);
                nextAncestors.add(node.getTitle());
                collectPublishedCandidates(node.getChildren(), nextAncestors, nodeById, out);
            }
        }
    }

    private static long parseLongSafe(String id) {
        if (StrUtil.isBlank(id)) {
            return 0L;
        }
        try {
            return Long.parseLong(id.trim());
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }

    private record RecentCandidate(NoteTreeNodeVO node, DocNode entity, List<String> parentPath) {
    }
}
