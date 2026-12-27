package com.zhige.module.site.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.PageVO;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.service.DocTaxonomyUtils;
import com.zhige.module.doc.service.NoteReaderService;
import com.zhige.module.doc.vo.NoteTreeNodeVO;
import com.zhige.module.site.vo.HomeCategoryVO;
import com.zhige.module.site.vo.HomeVO;
import com.zhige.module.site.vo.RecentDocVO;
import com.zhige.module.site.vo.SiteInfoVO;
import com.zhige.module.site.vo.TaxonomyCountVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class SiteHomeService {

    static final int MAX_RECENT_DOCS = 12;
    static final int MAX_TAG_CLOUD_SIZE = 40;
    static final int MAX_ARTICLES_PAGE_SIZE = 50;

    private static final Comparator<RecentCandidate> RECENT_ORDER = Comparator
            .comparing((RecentCandidate c) -> c.node().getLastPublishedAt(),
                    Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(c -> parseLongSafe(c.node().getId()), Comparator.reverseOrder());

    private static final Comparator<TaxonomyCountVO> TAXONOMY_COUNT_ORDER = Comparator
            .comparingInt(TaxonomyCountVO::getCount).reversed()
            .thenComparing(TaxonomyCountVO::getName, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(TaxonomyCountVO::getName);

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
        List<TaxonomyCountVO> articleCategories = aggregateArticleCategories(publishedCandidates);
        List<TaxonomyCountVO> tagCloud = aggregateTagCloud(publishedCandidates);

        int recentLimit = Math.min(MAX_RECENT_DOCS, publishedCandidates.size());
        List<RecentDocVO> recentDocs = new ArrayList<>(recentLimit);
        for (int i = 0; i < recentLimit; i++) {
            recentDocs.add(toRecentDocVO(publishedCandidates.get(i)));
        }

        return HomeVO.builder()
                .site(site)
                .firstDocSlug(firstDocSlug)
                .totalPublishedDocs(totalPublishedDocs)
                .topCategories(topCategories)
                .articleCategories(articleCategories)
                .tagCloud(tagCloud)
                .recentDocs(recentDocs)
                .build();
    }

    /**
     * Cold/hot separated filtered article pagination: reads only doc_node (never JOINs doc_content).
     */
    public PageVO<RecentDocVO> listHomeArticles(
            String category,
            String tag,
            int page,
            int size,
            boolean authenticated
    ) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_ARTICLES_PAGE_SIZE);
        String trimmedCategory = StrUtil.trimToEmpty(category);
        String trimmedTag = StrUtil.trimToEmpty(tag);

        List<DocNode> activeNodes = noteReaderService.loadAllActiveNodes();
        Map<Long, DocNode> nodeById = new HashMap<>(activeNodes.size());
        for (DocNode node : activeNodes) {
            if (node.getId() != null) {
                nodeById.put(node.getId(), node);
            }
        }
        List<NoteTreeNodeVO> visibleTree = noteReaderService.buildVisibleTree(activeNodes, authenticated);
        List<RecentCandidate> publishedCandidates = new ArrayList<>();
        collectPublishedCandidates(visibleTree, List.of(), nodeById, publishedCandidates);

        List<RecentCandidate> filtered = new ArrayList<>(publishedCandidates.size());
        for (RecentCandidate candidate : publishedCandidates) {
            DocNode entity = candidate.entity();
            if (!trimmedCategory.isEmpty()) {
                String docCategory = entity == null ? "" : StrUtil.trimToEmpty(entity.getCategory());
                if (!trimmedCategory.equals(docCategory)) {
                    continue;
                }
            }
            if (!trimmedTag.isEmpty()) {
                String storedTags = entity == null ? "" : entity.getTags();
                if (!DocTaxonomyUtils.hasTag(storedTags, trimmedTag)) {
                    continue;
                }
            }
            filtered.add(candidate);
        }

        filtered.sort(RECENT_ORDER);
        long total = filtered.size();
        long offset = (long) (safePage - 1) * safeSize;
        List<RecentDocVO> records;
        if (offset >= total) {
            records = List.of();
        } else {
            int fromIndex = (int) offset;
            int toIndex = (int) Math.min(offset + safeSize, total);
            records = new ArrayList<>(toIndex - fromIndex);
            for (int i = fromIndex; i < toIndex; i++) {
                records.add(toRecentDocVO(filtered.get(i)));
            }
        }
        return PageVO.of(records, total, safePage, safeSize);
    }

    private List<TaxonomyCountVO> aggregateArticleCategories(List<RecentCandidate> candidates) {
        Map<String, Integer> counts = new HashMap<>();
        for (RecentCandidate candidate : candidates) {
            DocNode entity = candidate.entity();
            String category = entity == null ? "" : StrUtil.trimToEmpty(entity.getCategory());
            if (!category.isEmpty()) {
                counts.merge(category, 1, Integer::sum);
            }
        }
        if (counts.isEmpty()) {
            return List.of();
        }
        List<TaxonomyCountVO> result = new ArrayList<>(counts.size());
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            result.add(new TaxonomyCountVO(entry.getKey(), entry.getValue()));
        }
        result.sort(TAXONOMY_COUNT_ORDER);
        return result;
    }

    private List<TaxonomyCountVO> aggregateTagCloud(List<RecentCandidate> candidates) {
        Map<String, TagAccumulator> byLowerKey = new HashMap<>();
        for (RecentCandidate candidate : candidates) {
            DocNode entity = candidate.entity();
            List<String> tags = DocTaxonomyUtils.parseTags(entity == null ? null : entity.getTags());
            if (tags.isEmpty()) {
                continue;
            }
            Set<String> seenInDoc = new HashSet<>(tags.size());
            for (String tag : tags) {
                String lowerKey = tag.toLowerCase(Locale.ROOT);
                if (!seenInDoc.add(lowerKey)) {
                    continue;
                }
                byLowerKey.computeIfAbsent(lowerKey, ignored -> new TagAccumulator()).record(tag);
            }
        }
        if (byLowerKey.isEmpty()) {
            return List.of();
        }
        List<TaxonomyCountVO> result = new ArrayList<>(byLowerKey.size());
        for (TagAccumulator acc : byLowerKey.values()) {
            result.add(new TaxonomyCountVO(acc.resolveDisplayName(), acc.totalCount));
        }
        result.sort(TAXONOMY_COUNT_ORDER);
        if (result.size() > MAX_TAG_CLOUD_SIZE) {
            return new ArrayList<>(result.subList(0, MAX_TAG_CLOUD_SIZE));
        }
        return result;
    }

    private RecentDocVO toRecentDocVO(RecentCandidate candidate) {
        NoteTreeNodeVO treeNode = candidate.node();
        DocNode entity = candidate.entity();
        LocalDateTime lastPublishedAt = treeNode.getLastPublishedAt();
        LocalDateTime updatedAt = treeNode.getUpdatedAt();
        return RecentDocVO.builder()
                .id(treeNode.getId())
                .slug(treeNode.getSlug())
                .title(treeNode.getTitle())
                .excerpt(entity == null ? "" : StrUtil.nullToEmpty(entity.getExcerpt()))
                .visibility(treeNode.getVisibility())
                .category(entity == null ? "" : StrUtil.trimToEmpty(entity.getCategory()))
                .tags(DocTaxonomyUtils.parseTags(entity == null ? null : entity.getTags()))
                .parentPath(candidate.parentPath())
                .wordCount(treeNode.getWordCount())
                .lastPublishedAt(lastPublishedAt)
                .updatedAt(updatedAt)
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
        if (DocConstants.NODE_TYPE_DOC.equals(node.getNodeType()) && node.isPublished() && node.isReadable()) {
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
        int count = (DocConstants.NODE_TYPE_DOC.equals(node.getNodeType()) && node.isPublished() && node.isReadable()) ? 1 : 0;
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
            if (DocConstants.NODE_TYPE_DOC.equals(node.getNodeType()) && node.isPublished() && node.isReadable()) {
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

    private static final class TagAccumulator {
        private int totalCount;
        private final Map<String, Integer> casingCounts = new LinkedHashMap<>();

        private void record(String casing) {
            totalCount++;
            casingCounts.merge(casing, 1, Integer::sum);
        }

        private String resolveDisplayName() {
            String bestName = "";
            int bestCount = -1;
            for (Map.Entry<String, Integer> entry : casingCounts.entrySet()) {
                if (entry.getValue() > bestCount) {
                    bestCount = entry.getValue();
                    bestName = entry.getKey();
                }
            }
            return bestName;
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
