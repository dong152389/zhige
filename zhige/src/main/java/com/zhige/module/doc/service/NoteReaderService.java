package com.zhige.module.doc.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhige.common.api.ErrorCodeConstants;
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

/**
 * 文档阅读查询服务，负责冷热分离的目录树构建、分类标签汇总、单篇阅读详情加载及上下篇导航计算。
 */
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
     * 冷热分离的目录树查询：仅查询 {@code doc_node} 表，严禁关联 {@code doc_content}。
     * 未登录访客结果通过 {@link ReaderCacheService} 读取公开目录树缓存。
     *
     * @param authenticated 当前请求是否已登录（站长态）
     * @return 可见目录树根节点列表
     */
    public List<NoteTreeNodeVO> getTree(boolean authenticated) {
        if (authenticated) {
            return buildVisibleTree(loadAllActiveNodes(), true);
        }
        return readerCacheService.getOrLoadPublicTree(() -> buildVisibleTree(loadAllActiveNodes(), false));
    }

    /**
     * 冷热分离的分类与标签汇总查询（供编辑器自动补全使用）：仅查询 {@code doc_node} 表。
     *
     * @return 去重且按大小写不敏感排序后的分类与标签集合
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

    /**
     * 根据路径标识（slug）加载文档阅读详情，包含可见性隔离校验、正文/大纲缓存读取、面包屑及同作用域上下篇导航。
     *
     * @param slug          文档路径标识
     * @param authenticated 当前请求是否已登录（站长态）
     * @return 文档阅读详情视图对象
     * @throws BizException 当文档不存在、非 DOC 节点，或访客无权访问私密/未发布文档时抛出
     */
    public NoteDetailVO getNoteBySlug(String slug, boolean authenticated) {
        String trimmedSlug = StrUtil.trim(slug);
        if (StrUtil.isBlank(trimmedSlug)) {
            throw new BizException(ErrorCodeConstants.DOC_NOT_FOUND);
        }

        DocNode node = docNodeMapper.selectOne(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getSlug, trimmedSlug)
                .eq(DocNode::getDeletedTs, 0L)
                .last("LIMIT 1"));
        if (node == null || !DocConstants.NODE_TYPE_DOC.equals(node.getNodeType())) {
            throw new BizException(ErrorCodeConstants.DOC_NOT_FOUND);
        }

        String visibility = effectiveVisibility(node);
        boolean published = Boolean.TRUE.equals(node.getIsPublished());
        if (!authenticated && (!DocConstants.VISIBILITY_PUBLIC.equals(visibility) || !published)) {
            throw new BizException(ErrorCodeConstants.DOC_NOT_FOUND);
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
     * 冷热分离辅助查询：仅从 {@code doc_node} 表加载全部未删除的活跃节点。
     *
     * @return 活跃目录节点列表；无数据时返回空列表
     */
    public List<DocNode> loadAllActiveNodes() {
        List<DocNode> nodes = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getDeletedTs, 0L)
                .orderByAsc(DocNode::getSortOrder)
                .orderByAsc(DocNode::getId));
        return CollUtil.isEmpty(nodes) ? List.of() : nodes;
    }

    /**
     * 将扁平目录节点列表组装为符合访问权限的可见目录树。
     *
     * @param nodes         活跃目录节点列表
     * @param authenticated 当前是否已登录（站长态）
     * @return 组装后的可见目录树根节点列表
     */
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

    /**
     * 解析节点的生效可见性；为空或未知值时默认回退为 {@link DocConstants#VISIBILITY_PUBLIC}。
     *
     * @param node 目录节点实体
     * @return 生效的可见性常量（PUBLIC 或 PRIVATE）
     */
    public static String effectiveVisibility(DocNode node) {
        if (node == null || StrUtil.isBlank(node.getVisibility())) {
            return DocConstants.VISIBILITY_PUBLIC;
        }
        return DocConstants.VISIBILITY_PRIVATE.equalsIgnoreCase(node.getVisibility().trim())
                ? DocConstants.VISIBILITY_PRIVATE
                : DocConstants.VISIBILITY_PUBLIC;
    }

    /**
     * 递归构建单个节点及其可见子树，同时使用访问集合防止异常环路导致栈溢出。
     *
     * @param node          当前待构建节点
     * @param childrenMap   按父节点 ID 分组的子节点映射
     * @param visiting      当前递归路径中正在访问的节点 ID 集合
     * @param authenticated 当前是否已登录（站长态）
     * @return 可见子树节点视图对象；若节点不可见则返回 {@code null}
     */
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

    /**
     * 收集与目标文档处于同一顶层作用域内的全部可读文档（用于计算上一篇/下一篇导航）。
     *
     * @param visibleTree 可见目录树
     * @param targetDocId 目标文档 ID 字符串
     * @return 同作用域内的有序可读文档节点列表
     */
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

    /**
     * 在可见目录树中查找包含目标文档的顶层根节点。
     *
     * @param visibleTree 可见目录树
     * @param targetDocId 目标文档 ID 字符串
     * @return 包含目标文档的顶层根节点；未找到时返回 {@code null}
     */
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

    /**
     * 判断指定子树中是否包含目标文档节点。
     *
     * @param node        当前子树根节点
     * @param targetDocId 目标文档 ID 字符串
     * @return 若子树包含目标节点则返回 {@code true}，否则返回 {@code false}
     */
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

    /**
     * 按前序深度优先遍历将子树中所有可读 DOC 节点扁平化输出到目标列表。
     *
     * @param nodes 待遍历节点列表
     * @param out   输出收集列表
     */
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

    /**
     * 在目录树中深度优先搜索目标文档，并记录从根到目标的完整面包屑路径。
     *
     * @param nodes       当前层级的节点列表
     * @param targetDocId 目标文档 ID 字符串
     * @param path        用于累积面包屑路径的可变列表
     * @return 若成功找到目标文档则返回 {@code true}，否则返回 {@code false}
     */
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

    /**
     * 将目录树节点视图对象转换为上一篇/下一篇导航链接对象。
     *
     * @param node 可读文档节点视图对象
     * @return 导航链接视图对象
     */
    private DocNavLinkVO toNavLink(NoteTreeNodeVO node) {
        return DocNavLinkVO.builder()
                .id(node.getId())
                .slug(node.getSlug())
                .title(node.getTitle())
                .build();
    }

    /**
     * 从数据库加载文档的已发布正文与已序列化 TOC 大纲。
     *
     * @param docId 文档节点 ID
     * @return 适合缓存的已发布正文及大纲包装对象
     */
    private ReaderCacheService.CachedDocContent loadPublishedDocContent(Long docId) {
        DocContent content = docContentMapper.selectById(docId);
        if (content == null) {
            return new ReaderCacheService.CachedDocContent("", List.of());
        }
        String publishedContent = StrUtil.nullToEmpty(content.getPublishedContent());
        List<TocItemVO> toc = parseTocJson(content.getPublishedTocJson(), docId);
        return new ReaderCacheService.CachedDocContent(publishedContent, toc);
    }

    /**
     * 从数据库加载未发布文档的草稿正文并实时提取 TOC 大纲（仅登录态使用）。
     *
     * @param docId 文档节点 ID
     * @return 草稿正文及实时提取的大纲包装对象
     */
    private ReaderCacheService.CachedDocContent loadDraftDocContent(Long docId) {
        DocContent content = docContentMapper.selectById(docId);
        if (content == null) {
            return new ReaderCacheService.CachedDocContent("", List.of());
        }
        String draftContent = StrUtil.nullToEmpty(content.getDraftContent());
        List<TocItemVO> toc = MarkdownTocExtractor.extractToc(draftContent);
        return new ReaderCacheService.CachedDocContent(draftContent, toc);
    }

    /**
     * 解析数据库中缓存的已发布 TOC JSON 字符串；解析异常时记录告警并降级返回空列表。
     *
     * @param tocJson TOC JSON 字符串
     * @param docId   文档节点 ID（用于告警日志定位）
     * @return 解析得到的 TOC 大纲项列表
     */
    private List<TocItemVO> parseTocJson(String tocJson, Long docId) {
        if (StrUtil.isBlank(tocJson)) {
            return List.of();
        }
        try {
            List<TocItemVO> parsed = JSON_MAPPER.readValue(tocJson, TOC_TYPE);
            return parsed == null ? List.of() : parsed;
        } catch (Exception ex) {
            log.warn("解析文档 {} 的已发布 TOC JSON 失败：{}", docId, ex.getMessage());
            return List.of();
        }
    }
}
