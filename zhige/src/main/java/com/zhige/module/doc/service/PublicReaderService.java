package com.zhige.module.doc.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.dto.VerifyBookPasswordRequest;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.vo.BookPasswordTeaserVO;
import com.zhige.module.doc.vo.DocBreadcrumbVO;
import com.zhige.module.doc.vo.DocNavLinkVO;
import com.zhige.module.doc.vo.PublicBookInfoVO;
import com.zhige.module.doc.vo.PublicBookReaderVO;
import com.zhige.module.doc.vo.PublicDocDetailVO;
import com.zhige.module.doc.vo.PublicDocTreeNodeVO;
import com.zhige.module.doc.vo.TocItemVO;
import com.zhige.module.doc.vo.VerifyBookPasswordVO;
import com.zhige.module.kb.constant.KbConstants;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.entity.KbInteraction;
import com.zhige.module.kb.mapper.KbBookMapper;
import com.zhige.module.kb.mapper.KbInteractionMapper;
import com.zhige.module.kb.service.KbAccessService;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import com.zhige.security.JwtTokenService;
import com.zhige.security.RateLimitService;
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

@Slf4j
@Service
@RequiredArgsConstructor
public class PublicReaderService {

    static final int PASSWORD_VERIFY_MAX_REQUESTS = 5;
    static final int PASSWORD_VERIFY_WINDOW_SECONDS = 60;

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<List<TocItemVO>> TOC_TYPE = new TypeReference<>() {};
    private static final Comparator<DocNode> NODE_ORDER = Comparator
            .comparingInt((DocNode n) -> n.getSortOrder() == null ? 0 : n.getSortOrder())
            .thenComparingLong(n -> n.getId() == null ? 0L : n.getId());

    private final SysUserMapper sysUserMapper;
    private final KbBookMapper kbBookMapper;
    private final KbInteractionMapper kbInteractionMapper;
    private final DocNodeMapper docNodeMapper;
    private final DocContentMapper docContentMapper;
    private final KbAccessService kbAccessService;
    private final JwtTokenService jwtTokenService;
    private final RateLimitService rateLimitService;
    private final ReaderCacheService readerCacheService;

    public PublicBookReaderVO getBookReader(
            String username,
            String bookSlug,
            Long currentUserId,
            String bookAccessToken
    ) {
        ResolvedBook resolved = resolveActiveOwnerAndBook(username, bookSlug);
        KbBook book = resolved.book();
        SysUser owner = resolved.owner();
        assertCanReadWithTeaser(currentUserId, book, owner, bookAccessToken);

        List<PublicDocTreeNodeVO> visibleTree = readerCacheService.getOrLoadTree(
                book.getId(),
                () -> loadAndBuildVisibleTree(book.getId())
        );

        List<PublicDocTreeNodeVO> readableDocs = new ArrayList<>();
        flattenReadableDocs(visibleTree, readableDocs);
        String firstDocSlug = readableDocs.isEmpty() ? null : readableDocs.getFirst().getSlug();
        long docCount = readableDocs.size();

        Set<String> actions = loadUserActions(currentUserId, book.getId());
        boolean isOwner = currentUserId != null && currentUserId.equals(book.getOwnerId());

        kbBookMapper.incrementViewCount(book.getId());
        long viewCount = Math.max(0L, book.getViewCount() == null ? 0L : book.getViewCount()) + 1L;

        PublicBookInfoVO bookInfo = PublicBookInfoVO.builder()
                .id(String.valueOf(book.getId()))
                .slug(book.getSlug())
                .name(book.getName())
                .description(StrUtil.nullToEmpty(book.getDescription()))
                .coverUrl(StrUtil.nullToEmpty(book.getCoverUrl()))
                .category(book.getCategory())
                .visibility(book.getVisibility())
                .likeCount(Math.max(0, book.getLikeCount() == null ? 0 : book.getLikeCount()))
                .starCount(Math.max(0, book.getStarCount() == null ? 0 : book.getStarCount()))
                .viewCount(viewCount)
                .docCount(docCount)
                .liked(actions.contains(KbConstants.ACTION_LIKE))
                .starred(actions.contains(KbConstants.ACTION_STAR))
                .isOwner(isOwner)
                .ownerUsername(StrUtil.nullToEmpty(owner.getUsername()))
                .ownerNickname(StrUtil.nullToEmpty(owner.getNickname()))
                .ownerAvatarUrl(StrUtil.nullToEmpty(owner.getAvatarUrl()))
                .updatedAt(book.getUpdatedAt())
                .build();

        return PublicBookReaderVO.builder()
                .book(bookInfo)
                .firstDocSlug(firstDocSlug)
                .tree(visibleTree)
                .build();
    }

    public VerifyBookPasswordVO verifyPassword(
            String username,
            String bookSlug,
            VerifyBookPasswordRequest request,
            String clientIp
    ) {
        String normalizedUser = StrUtil.trimToEmpty(username).toLowerCase(Locale.ROOT);
        String normalizedSlug = StrUtil.trimToEmpty(bookSlug).toLowerCase(Locale.ROOT);
        String safeIp = StrUtil.blankToDefault(StrUtil.trim(clientIp), "unknown");
        rateLimitService.checkAndConsume(
                "book:pwd:" + safeIp + ":" + normalizedUser + ":" + normalizedSlug,
                PASSWORD_VERIFY_MAX_REQUESTS,
                PASSWORD_VERIFY_WINDOW_SECONDS
        );

        ResolvedBook resolved = resolveActiveOwnerAndBook(username, bookSlug);
        KbBook book = resolved.book();

        if (!KbConstants.AUDIT_STATUS_NORMAL.equals(book.getAuditStatus())) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在或已下架");
        }
        if (!KbConstants.VISIBILITY_PASSWORD.equals(book.getVisibility())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该知识库未启用密码访问");
        }
        if (StrUtil.isBlank(book.getAccessPasswordHash())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "该知识库未设置访问密码");
        }

        String rawPassword = request == null ? null : request.getPassword();
        if (StrUtil.isBlank(rawPassword) || !matchesPassword(rawPassword, book.getAccessPasswordHash())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "访问密码错误");
        }

        int passwordVersion = book.getPasswordVersion() == null ? 0 : book.getPasswordVersion();
        String token = jwtTokenService.createBookAccessToken(book.getId(), passwordVersion);
        return VerifyBookPasswordVO.builder()
                .bookAccessToken(token)
                .expiresIn(jwtTokenService.getBookAccessTokenExpiresInSeconds())
                .build();
    }

    public PublicDocDetailVO getDocDetail(
            String username,
            String bookSlug,
            String docSlug,
            Long currentUserId,
            String bookAccessToken
    ) {
        ResolvedBook resolved = resolveActiveOwnerAndBook(username, bookSlug);
        KbBook book = resolved.book();
        SysUser owner = resolved.owner();
        assertCanReadWithTeaser(currentUserId, book, owner, bookAccessToken);

        String trimmedDocSlug = StrUtil.trim(docSlug);
        if (StrUtil.isBlank(trimmedDocSlug)) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在或未发布");
        }

        DocNode node = docNodeMapper.selectOne(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getBookId, book.getId())
                .eq(DocNode::getSlug, trimmedDocSlug)
                .eq(DocNode::getDeletedTs, 0L)
                .last("LIMIT 1"));
        if (node == null
                || !DocConstants.NODE_TYPE_DOC.equals(node.getNodeType())
                || !Boolean.TRUE.equals(node.getIsPublished())) {
            throw new BizException(ErrorCode.NOT_FOUND, "文档不存在或未发布");
        }

        ReaderCacheService.CachedDocContent cachedContent = readerCacheService.getOrLoadDocContent(
                node.getId(),
                () -> loadPublishedDocContent(node.getId())
        );

        List<PublicDocTreeNodeVO> visibleTree = readerCacheService.getOrLoadTree(
                book.getId(),
                () -> loadAndBuildVisibleTree(book.getId())
        );

        String targetDocId = String.valueOf(node.getId());
        List<DocBreadcrumbVO> breadcrumbs = new ArrayList<>();
        if (!findBreadcrumbs(visibleTree, targetDocId, breadcrumbs)) {
            breadcrumbs.add(DocBreadcrumbVO.builder()
                    .title(node.getTitle())
                    .slug(node.getSlug())
                    .readable(true)
                    .build());
        }

        List<PublicDocTreeNodeVO> readableDocs = new ArrayList<>();
        flattenReadableDocs(visibleTree, readableDocs);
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

        return PublicDocDetailVO.builder()
                .id(targetDocId)
                .bookId(String.valueOf(book.getId()))
                .slug(node.getSlug())
                .title(node.getTitle())
                .content(cachedContent.content())
                .toc(cachedContent.toc())
                .wordCount(node.getWordCount() == null ? 0 : node.getWordCount())
                .currentVersionNo(node.getCurrentVersionNo() == null ? 0 : node.getCurrentVersionNo())
                .lastPublishedAt(node.getLastPublishedAt())
                .updatedAt(node.getUpdatedAt())
                .breadcrumbs(breadcrumbs)
                .prevDoc(prevDoc)
                .nextDoc(nextDoc)
                .build();
    }

    /**
     * Cold/hot separated reader tree query: reads ONLY doc_node, never joins doc_content.
     */
    List<PublicDocTreeNodeVO> loadAndBuildVisibleTree(Long bookId) {
        List<DocNode> nodes = docNodeMapper.selectList(new LambdaQueryWrapper<DocNode>()
                .eq(DocNode::getBookId, bookId)
                .eq(DocNode::getDeletedTs, 0L)
                .orderByAsc(DocNode::getSortOrder)
                .orderByAsc(DocNode::getId));
        return buildVisibleTree(nodes);
    }

    List<PublicDocTreeNodeVO> buildVisibleTree(List<DocNode> nodes) {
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

        List<PublicDocTreeNodeVO> roots = new ArrayList<>();
        Set<Long> visiting = new HashSet<>();
        for (DocNode node : sorted) {
            long parentId = node.getParentId() == null ? DocConstants.ROOT_PARENT_ID : node.getParentId();
            if (parentId == DocConstants.ROOT_PARENT_ID || !nodeMap.containsKey(parentId)) {
                PublicDocTreeNodeVO vo = buildVisibleSubtree(node, childrenMap, visiting);
                if (vo != null) {
                    roots.add(vo);
                }
            }
        }
        return roots;
    }

    private PublicDocTreeNodeVO buildVisibleSubtree(
            DocNode node,
            Map<Long, List<DocNode>> childrenMap,
            Set<Long> visiting
    ) {
        if (node == null || !visiting.add(node.getId())) {
            return null;
        }
        try {
            List<PublicDocTreeNodeVO> visibleChildren = new ArrayList<>();
            for (DocNode child : childrenMap.getOrDefault(node.getId(), List.of())) {
                PublicDocTreeNodeVO childVo = buildVisibleSubtree(child, childrenMap, visiting);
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
                readable = Boolean.TRUE.equals(node.getIsPublished());
                include = readable || !visibleChildren.isEmpty();
            } else if (DocConstants.NODE_TYPE_GROUP.equals(nodeType)) {
                readable = false;
                include = !visibleChildren.isEmpty();
            } else {
                return null;
            }

            if (!include) {
                return null;
            }

            long parentId = node.getParentId() == null ? DocConstants.ROOT_PARENT_ID : node.getParentId();
            return PublicDocTreeNodeVO.builder()
                    .id(String.valueOf(node.getId()))
                    .parentId(String.valueOf(parentId))
                    .nodeType(nodeType)
                    .slug(node.getSlug())
                    .title(node.getTitle())
                    .externalUrl(node.getExternalUrl())
                    .depth(node.getDepth() == null ? 1 : node.getDepth())
                    .readable(readable)
                    .children(visibleChildren)
                    .build();
        } finally {
            visiting.remove(node.getId());
        }
    }

    private void flattenReadableDocs(List<PublicDocTreeNodeVO> nodes, List<PublicDocTreeNodeVO> out) {
        if (CollUtil.isEmpty(nodes)) {
            return;
        }
        for (PublicDocTreeNodeVO node : nodes) {
            if (DocConstants.NODE_TYPE_DOC.equals(node.getNodeType()) && node.isReadable()) {
                out.add(node);
            }
            if (CollUtil.isNotEmpty(node.getChildren())) {
                flattenReadableDocs(node.getChildren(), out);
            }
        }
    }

    private boolean findBreadcrumbs(
            List<PublicDocTreeNodeVO> nodes,
            String targetDocId,
            List<DocBreadcrumbVO> path
    ) {
        if (CollUtil.isEmpty(nodes)) {
            return false;
        }
        for (PublicDocTreeNodeVO node : nodes) {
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

    private DocNavLinkVO toNavLink(PublicDocTreeNodeVO node) {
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

    private Set<String> loadUserActions(Long userId, Long bookId) {
        if (userId == null || bookId == null) {
            return Set.of();
        }
        List<KbInteraction> interactions = kbInteractionMapper.selectList(new LambdaQueryWrapper<KbInteraction>()
                .eq(KbInteraction::getUserId, userId)
                .eq(KbInteraction::getBookId, bookId));
        if (CollUtil.isEmpty(interactions)) {
            return Set.of();
        }
        Set<String> actions = new HashSet<>(interactions.size());
        for (KbInteraction interaction : interactions) {
            actions.add(interaction.getActionType());
        }
        return actions;
    }

    private ResolvedBook resolveActiveOwnerAndBook(String username, String bookSlug) {
        String trimmedUsername = StrUtil.trim(username);
        String trimmedSlug = StrUtil.trim(bookSlug);
        if (StrUtil.isBlank(trimmedUsername) || StrUtil.isBlank(trimmedSlug)) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在");
        }

        SysUser owner = sysUserMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, trimmedUsername)
                .last("LIMIT 1"));
        if (owner == null || !Integer.valueOf(1).equals(owner.getStatus())) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在");
        }

        KbBook book = kbBookMapper.selectOne(new LambdaQueryWrapper<KbBook>()
                .eq(KbBook::getOwnerId, owner.getId())
                .eq(KbBook::getSlug, trimmedSlug)
                .eq(KbBook::getDeletedTs, 0L)
                .last("LIMIT 1"));
        if (book == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "知识库不存在");
        }
        return new ResolvedBook(owner, book);
    }

    private void assertCanReadWithTeaser(Long currentUserId, KbBook book, SysUser owner, String bookAccessToken) {
        try {
            kbAccessService.assertCanRead(currentUserId, book, bookAccessToken);
        } catch (BizException ex) {
            if (ex.getErrorCode() == ErrorCode.BOOK_PASSWORD_REQUIRED) {
                String message = StrUtil.isBlank(ex.getMessage())
                        || ErrorCode.BOOK_PASSWORD_REQUIRED.getMessage().equals(ex.getMessage())
                        ? "请输入知识库访问密码"
                        : ex.getMessage();
                throw new BizException(ErrorCode.BOOK_PASSWORD_REQUIRED, message, BookPasswordTeaserVO.of(book, owner));
            }
            throw ex;
        }
    }

    private boolean matchesPassword(String rawPassword, String passwordHash) {
        try {
            return BCrypt.checkpw(rawPassword, passwordHash);
        } catch (IllegalArgumentException ex) {
            log.warn("Invalid BCrypt hash encountered during book password verification");
            return false;
        }
    }

    private record ResolvedBook(SysUser owner, KbBook book) {
    }
}
