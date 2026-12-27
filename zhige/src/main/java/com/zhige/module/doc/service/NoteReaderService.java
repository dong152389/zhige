package com.zhige.module.doc.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.vo.DocBreadcrumbVO;
import com.zhige.module.doc.vo.DocNavLinkVO;
import com.zhige.module.doc.vo.NoteDetailVO;
import com.zhige.module.doc.vo.NoteTaxonomiesVO;
import com.zhige.module.doc.vo.NoteTreeNodeVO;
import com.zhige.module.doc.vo.TocItemVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

@Slf4j
@Service
@RequiredArgsConstructor
public class NoteReaderService {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<List<TocItemVO>> TOC_TYPE = new TypeReference<>() {};
    static final Comparator<DocNode> NODE_ORDER = Comparator
            .comparingInt((DocNode n) -> n.getSortOrder() == null ? 0 : n.getSortOrder())
            .thenComparingLong(n -> n.getId() == null ? 0L : n.getId());

    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;
    private final ReaderCacheService readerCacheService;

    /**
     * Cold/hot separated tree query: reads ONLY doc_node, never joins doc_content.
     */
    public List<NoteTreeNodeVO> getTree(boolean authenticated) {
        if (authenticated) {
            return buildVisibleTree(loadAllActiveNodes(), true);
        }
        return readerCacheService.getOrLoadPublicTree(() -> buildVisibleTree(loadAllActiveNodes(), false));
    }

    /**
     * Cold/hot separated taxonomy query for editor autocomplete: reads ONLY doc_node.
     */
    public NoteTaxonomiesVO getTaxonomies() {
        List<DocNode> docs = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .select(DocNode::getCategory, DocNode::getTags)
                .eq(DocNode::getDeletedTs, 0L)
                .eq(DocNode::getNodeType, DocConstants.NODE_TYPE_DOC)
                .orderByAsc(DocNode::getId));
        if (CollUtil.isEmpty(docs)) {
            return NoteTaxonomiesVO.builder()
                    .categories(List.of())
                    .tags(List.of())
                    .build();
        }
        Comparator<String> nameOrder = String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder());
        Set<String> categories = new TreeSet<>(nameOrder);
        Map<String, String> tagsByLower = new HashMap<>();
        for (DocNode doc : docs) {
            String category = StrUtil.trimToEmpty(doc.getCategory());
            if (!category.isEmpty()) {
                categories.add(category);
            }
            for (String tag : DocTaxonomyUtils.parseTags(doc.getTags())) {
                tagsByLower.putIfAbsent(tag.toLowerCase(Locale.ROOT), tag);
            }
        }
        List<String> sortedTags = new ArrayList<>(tagsByLower.values());
        sortedTags.sort(nameOrder);
        return NoteTaxonomiesVO.builder()
                .categories(new ArrayList<>(categories))
                .tags(sortedTags)
                .build();
    }

    public NoteDetailVO getNoteBySlug(String slug, boolean authenticated) {
        String trimmedSlug = StrUtil.trim(slug);
        if (StrUtil.isBlank(trimmedSlug)) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }

        DocNode node = docNodeMapper.selectOne(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getSlug, trimmedSlug)
                .eq(DocNode::getDeletedTs, 0L)
                .last("LIMIT 1"));
        if (node == null || !DocConstants.NODE_TYPE_DOC.equals(node.getNodeType())) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }

        String visibility = effectiveVisibility(node);
        boolean published = Boolean.TRUE.equals(node.getIsPublished());
        if (!authenticated && (!DocConstants.VISIBILITY_PUBLIC.equals(visibility) || !published)) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在");
        }

        ReaderCacheService.CachedDocContent resolvedContent;
        int wordCount;
        if (published) {
            resolvedContent = readerCacheService.getOrLoadDocContent(
                    node.getId(),
                    () -> loadPublishedDocContent(node.getId())
            );
            wordCount = node.getWordCount() == null ? 0 : node.getWordCount();
        } else {
            resolvedContent = loadDraftDocContent(node.getId());
            wordCount = MarkdownTocExtractor.countWords(resolvedContent.content());
        }

        List<NoteTreeNodeVO> visibleTree = getTree(authenticated);
        String targetDocId = String.valueOf(node.getId());

        List<DocBreadcrumbVO> breadcrumbs = new ArrayList<>();
        if (!findBreadcrumbs(visibleTree, targetDocId, breadcrumbs)) {
            breadcrumbs.add(DocBreadcrumbVO.builder()
                    .title(node.getTitle())
                    .slug(node.getSlug())
                    .readable(true)
                    .build());
        }

        List<NoteTreeNodeVO> readableDocs = collectScopedReadableDocs(visibleTree, targetDocId);
        DocNavLinkVO prevDoc = null;
        DocNavLinkVO nextDoc = null;
        for (int i = 0; i < readableDocs.size(); i++) {
            if (Objects.equals(readableDocs.get(i).getId(), targetDocId)) {
                if (i > 0) {
                    prevDoc = toNavLink(readableDocs.get(i - 1));
                }
                if (i + 1 < readableDocs.size()) {
                    nextDoc = toNavLink(readableDocs.get(i + 1));
                }
                break;
            }
        }

        return NoteDetailVO.builder()
                .id(targetDocId)
                .slug(node.getSlug())
                .title(node.getTitle())
                .content(resolvedContent.content())
                .toc(resolvedContent.toc())
                .visibility(visibility)
                .category(StrUtil.trimToEmpty(node.getCategory()))
                .tags(DocTaxonomyUtils.parseTags(node.getTags()))
                .isPublished(published)
                .hasUnpublishedChanges(Boolean.TRUE.equals(node.getHasUnpublishedChanges()))
                .currentVersionNo(node.getCurrentVersionNo() == null ? 0 : node.getCurrentVersionNo())
                .wordCount(wordCount)
                .excerpt(StrUtil.nullToEmpty(node.getExcerpt()))
                .lastPublishedAt(node.getLastPublishedAt())
                .updatedAt(node.getUpdatedAt())
                .breadcrumbs(breadcrumbs)
                .prevDoc(prevDoc)
                .nextDoc(nextDoc)
                .build();
    }

    /**
     * Cold/hot separated helper reading ONLY doc_node.
     */
    public List<DocNode> loadAllActiveNodes() {
        List<DocNode> nodes = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getDeletedTs, 0L)
                .orderByAsc(DocNode::getSortOrder)
                .orderByAsc(DocNode::getId));
        return CollUtil.isEmpty(nodes) ? List.of() : nodes;
    }

    public List<NoteTreeNodeVO> buildVisibleTree(List<DocNode> nodes, boolean authenticated) {
        if (CollUtil.isEmpty(nodes)) {
            return List.of();
        }
        List<DocNode> sorted = new ArrayList<>(nodes);
        sorted.sort(NODE_ORDER);

        Map<Long, DocNode> nodeMap = new HashMap<>(sorted.size());
        Map<Long, List<DocNode>> childrenMap = new HashMap<>();
        for (DocNode node : sorted) {
            nodeMap.put(node.getId(), node);
            long parentId = node.getParentId() == null ? DocConstants.ROOT_PARENT_ID : node.getParentId();
            childrenMap.computeIfAbsent(parentId, ignored -> new ArrayList<>()).add(node);
        }

        List<NoteTreeNodeVO> roots = new ArrayList<>();
        Set<Long> visiting = new HashSet<>();
        for (DocNode node : sorted) {
            long parentId = node.getParentId() == null ? DocConstants.ROOT_PARENT_ID : node.getParentId();
            if (parentId == DocConstants.ROOT_PARENT_ID || !nodeMap.containsKey(parentId)) {
                NoteTreeNodeVO vo = buildVisibleSubtree(node, childrenMap, visiting, authenticated);
                if (vo != null) {
                    roots.add(vo);
                }
            }
        }
        return roots;
    }

    public static String effectiveVisibility(DocNode node) {
        if (node == null || StrUtil.isBlank(node.getVisibility())) {
            return DocConstants.VISIBILITY_PUBLIC;
        }
        return DocConstants.VISIBILITY_PRIVATE.equalsIgnoreCase(node.getVisibility().trim())
                ? DocConstants.VISIBILITY_PRIVATE
                : DocConstants.VISIBILITY_PUBLIC;
    }

    private NoteTreeNodeVO buildVisibleSubtree(
            DocNode node,
            Map<Long, List<DocNode>> childrenMap,
            Set<Long> visiting,
            boolean authenticated
    ) {
        if (node == null || !visiting.add(node.getId())) {
            return null;
        }
        try {
            List<NoteTreeNodeVO> visibleChildren = new ArrayList<>();
            for (DocNode child : childrenMap.getOrDefault(node.getId(), List.of())) {
                NoteTreeNodeVO childVo = buildVisibleSubtree(child, childrenMap, visiting, authenticated);
                if (childVo != null) {
                    visibleChildren.add(childVo);
                }
            }

            String nodeType = node.getNodeType();
            boolean readable;
            boolean include;
            if (DocConstants.NODE_TYPE_LINK.equals(nodeType)) {
                readable = false;
                include = true;
            } else if (DocConstants.NODE_TYPE_DOC.equals(nodeType)) {
                if (authenticated) {
                    readable = true;
                    include = true;
                } else {
                    readable = DocConstants.VISIBILITY_PUBLIC.equals(effectiveVisibility(node))
                            && Boolean.TRUE.equals(node.getIsPublished());
                    include = readable || !visibleChildren.isEmpty();
                }
            } else if (DocConstants.NODE_TYPE_GROUP.equals(nodeType)) {
                readable = false;
                include = authenticated || !visibleChildren.isEmpty();
            } else {
                return null;
            }

            if (!include) {
                return null;
            }

            NoteTreeNodeVO vo = NoteTreeNodeVO.fromEntity(node, readable);
            vo.setChildren(visibleChildren);
            return vo;
        } finally {
            visiting.remove(node.getId());
        }
    }

    private List<NoteTreeNodeVO> collectScopedReadableDocs(List<NoteTreeNodeVO> visibleTree, String targetDocId) {
        NoteTreeNodeVO activeRoot = findContainingRoot(visibleTree, targetDocId);
        if (activeRoot == null) {
            return List.of();
        }
        List<NoteTreeNodeVO> scopedDocs = new ArrayList<>();
        if (DocConstants.NODE_TYPE_GROUP.equals(activeRoot.getNodeType())
                || CollUtil.isNotEmpty(activeRoot.getChildren())) {
            flattenReadableDocs(List.of(activeRoot), scopedDocs);
            return scopedDocs;
        }
        for (NoteTreeNodeVO root : visibleTree) {
            if (DocConstants.NODE_TYPE_DOC.equals(root.getNodeType())
                    && CollUtil.isEmpty(root.getChildren())
                    && root.isReadable()) {
                scopedDocs.add(root);
            }
        }
        return scopedDocs;
    }

    private NoteTreeNodeVO findContainingRoot(List<NoteTreeNodeVO> visibleTree, String targetDocId) {
        if (CollUtil.isEmpty(visibleTree)) {
            return null;
        }
        for (NoteTreeNodeVO root : visibleTree) {
            if (containsNode(root, targetDocId)) {
                return root;
            }
        }
        return null;
    }

    private boolean containsNode(NoteTreeNodeVO node, String targetDocId) {
        if (node == null) {
            return false;
        }
        if (Objects.equals(node.getId(), targetDocId)) {
            return true;
        }
        if (CollUtil.isEmpty(node.getChildren())) {
            return false;
        }
        for (NoteTreeNodeVO child : node.getChildren()) {
            if (containsNode(child, targetDocId)) {
                return true;
            }
        }
        return false;
    }

    private void flattenReadableDocs(List<NoteTreeNodeVO> nodes, List<NoteTreeNodeVO> out) {
        if (CollUtil.isEmpty(nodes)) {
            return;
        }
        for (NoteTreeNodeVO node : nodes) {
            if (DocConstants.NODE_TYPE_DOC.equals(node.getNodeType()) && node.isReadable()) {
                out.add(node);
            }
            if (CollUtil.isNotEmpty(node.getChildren())) {
                flattenReadableDocs(node.getChildren(), out);
            }
        }
    }

    private boolean findBreadcrumbs(
            List<NoteTreeNodeVO> nodes,
            String targetDocId,
            List<DocBreadcrumbVO> path
    ) {
        if (CollUtil.isEmpty(nodes)) {
            return false;
        }
        for (NoteTreeNodeVO node : nodes) {
            path.add(DocBreadcrumbVO.builder()
                    .title(node.getTitle())
                    .slug(node.getSlug())
                    .readable(node.isReadable())
                    .build());
            if (Objects.equals(node.getId(), targetDocId)) {
                return true;
            }
            if (findBreadcrumbs(node.getChildren(), targetDocId, path)) {
                return true;
            }
            path.removeLast();
        }
        return false;
    }

    private DocNavLinkVO toNavLink(NoteTreeNodeVO node) {
        return DocNavLinkVO.builder()
                .id(node.getId())
                .slug(node.getSlug())
                .title(node.getTitle())
                .build();
    }

    private ReaderCacheService.CachedDocContent loadPublishedDocContent(Long docId) {
        DocContent content = docContentMapper.selectById(docId);
        if (content == null) {
            return new ReaderCacheService.CachedDocContent("", List.of());
        }
        String publishedContent = StrUtil.nullToEmpty(content.getPublishedContent());
        List<TocItemVO> toc = parseTocJson(content.getPublishedTocJson(), docId);
        return new ReaderCacheService.CachedDocContent(publishedContent, toc);
    }

    private ReaderCacheService.CachedDocContent loadDraftDocContent(Long docId) {
        DocContent content = docContentMapper.selectById(docId);
        if (content == null) {
            return new ReaderCacheService.CachedDocContent("", List.of());
        }
        String draftContent = StrUtil.nullToEmpty(content.getDraftContent());
        List<TocItemVO> toc = MarkdownTocExtractor.extractToc(draftContent);
        return new ReaderCacheService.CachedDocContent(draftContent, toc);
    }

    private List<TocItemVO> parseTocJson(String tocJson, Long docId) {
        if (StrUtil.isBlank(tocJson)) {
            return List.of();
        }
        try {
            List<TocItemVO> parsed = JSON_MAPPER.readValue(tocJson, TOC_TYPE);
            return parsed == null ? List.of() : parsed;
        } catch (Exception ex) {
            log.warn("Failed to parse published_toc_json for doc {}: {}", docId, ex.getMessage());
            return List.of();
        }
    }
}
