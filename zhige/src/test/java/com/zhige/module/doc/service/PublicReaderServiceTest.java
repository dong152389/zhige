package com.zhige.module.doc.service;

import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.dto.VerifyBookPasswordRequest;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.event.BookTreeChangedEvent;
import com.zhige.module.doc.event.DocDeletedEvent;
import com.zhige.module.doc.event.DocPublishedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.vo.BookPasswordTeaserVO;
import com.zhige.module.doc.vo.DocBreadcrumbVO;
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
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublicReaderServiceTest {

    @Mock
    private SysUserMapper sysUserMapper;

    @Mock
    private KbBookMapper kbBookMapper;

    @Mock
    private KbInteractionMapper kbInteractionMapper;

    @Mock
    private DocNodeMapper docNodeMapper;

    @Mock
    private DocContentMapper docContentMapper;

    @Mock
    private RateLimitService rateLimitService;

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private JwtTokenService jwtTokenService;
    private KbAccessService kbAccessService;
    private ReaderCacheService readerCacheService;
    private PublicReaderService publicReaderService;

    private SysUser owner;

    @BeforeAll
    static void initTableInfo() {
        MybatisConfiguration config = new MybatisConfiguration();
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(config, ""), SysUser.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(config, ""), KbBook.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(config, ""), KbInteraction.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(config, ""), DocNode.class);
    }

    @BeforeEach
    void setUp() {
        ZhigeProperties props = new ZhigeProperties();
        props.getJwt().setSecret("zhige-test-secret-key-at-least-32-bytes-long-12345");
        props.getJwt().setBookAccessTokenExpireHours(24);
        jwtTokenService = new JwtTokenService(props);
        kbAccessService = new KbAccessService(kbBookMapper, jwtTokenService);
        readerCacheService = new ReaderCacheService(redisTemplate);
        publicReaderService = new PublicReaderService(
                sysUserMapper,
                kbBookMapper,
                kbInteractionMapper,
                docNodeMapper,
                docContentMapper,
                kbAccessService,
                jwtTokenService,
                rateLimitService,
                readerCacheService
        );

        owner = SysUser.builder()
                .id(1L)
                .username("alice")
                .nickname("Alice")
                .avatarUrl("https://cdn.example.com/alice.png")
                .status(1)
                .build();

        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    @Test
    void getBookReaderFiltersVisibleTreeComputesFirstDocAndDocCountWithoutTouchingDocContent() {
        KbBook book = publicBook(100L, 1L, "spring-notes", KbConstants.AUDIT_STATUS_NORMAL);
        when(sysUserMapper.selectOne(any())).thenReturn(owner);
        when(kbBookMapper.selectOne(any())).thenReturn(book);
        when(kbInteractionMapper.selectList(any())).thenReturn(List.of(
                KbInteraction.builder().userId(2L).bookId(100L).actionType(KbConstants.ACTION_LIKE).build()
        ));

        DocNode rootDraft = node(1L, 0L, DocConstants.NODE_TYPE_DOC, "draft-root", "Draft Root", 0, 1, false, null);
        DocNode rootPubDoc = node(2L, 0L, DocConstants.NODE_TYPE_DOC, "intro", "Intro", 10, 1, true, null);
        DocNode emptyGroup = node(3L, 0L, DocConstants.NODE_TYPE_GROUP, "empty-g", "Empty Group", 20, 1, false, null);
        DocNode nestedGroupWithOnlyDraft = node(31L, 3L, DocConstants.NODE_TYPE_DOC, "g-draft", "Draft In Group", 0, 2, false, null);
        DocNode visibleGroup = node(4L, 0L, DocConstants.NODE_TYPE_GROUP, "guide", "Guide", 30, 1, false, null);
        DocNode childPubDoc = node(41L, 4L, DocConstants.NODE_TYPE_DOC, "setup", "Setup", 0, 2, true, null);
        DocNode childDraftParent = node(42L, 4L, DocConstants.NODE_TYPE_DOC, "advanced", "Advanced", 10, 2, false, null);
        DocNode grandChildPub = node(421L, 42L, DocConstants.NODE_TYPE_DOC, "caching", "Caching", 0, 3, true, null);
        DocNode groupWithOnlyLink = node(5L, 0L, DocConstants.NODE_TYPE_GROUP, "links", "Links", 40, 1, false, null);
        DocNode externalLink = node(51L, 5L, DocConstants.NODE_TYPE_LINK, "official", "Official Docs", 0, 2, false, "https://spring.io");

        when(docNodeMapper.selectList(any())).thenReturn(List.of(
                rootDraft, rootPubDoc, emptyGroup, nestedGroupWithOnlyDraft,
                visibleGroup, childPubDoc, childDraftParent, grandChildPub,
                groupWithOnlyLink, externalLink
        ));

        PublicBookReaderVO reader = publicReaderService.getBookReader("alice", "spring-notes", 2L, null);

        verifyNoInteractions(docContentMapper);
        verify(kbBookMapper).incrementViewCount(100L);

        assertThat(reader.getFirstDocSlug()).isEqualTo("intro");
        assertThat(reader.getBook().getDocCount()).isEqualTo(3L);
        assertThat(reader.getBook().getViewCount()).isEqualTo(11L);
        assertThat(reader.getBook().isLiked()).isTrue();
        assertThat(reader.getBook().isStarred()).isFalse();
        assertThat(reader.getBook().isOwner()).isFalse();

        assertThat(reader.getTree()).extracting(PublicDocTreeNodeVO::getSlug)
                .containsExactly("intro", "guide", "links");
        PublicDocTreeNodeVO guideNode = reader.getTree().get(1);
        assertThat(guideNode.isReadable()).isFalse();
        assertThat(guideNode.getChildren()).extracting(PublicDocTreeNodeVO::getSlug)
                .containsExactly("setup", "advanced");
        assertThat(guideNode.getChildren().get(1).isReadable()).isFalse();
        assertThat(guideNode.getChildren().get(1).getChildren()).extracting(PublicDocTreeNodeVO::getSlug)
                .containsExactly("caching");
        assertThat(reader.getTree().get(2).getChildren()).extracting(PublicDocTreeNodeVO::getExternalUrl)
                .containsExactly("https://spring.io");

        String json = JsonMapper.builder().build().writeValueAsString(reader);
        assertThat(json).contains("\"isOwner\":false");
        assertThat(json).doesNotContain("accessPasswordHash");
    }

    @Test
    void getDocDetailComputesPreOrderDfsPrevNextAndBreadcrumbs() {
        KbBook book = publicBook(100L, 1L, "spring-notes", KbConstants.AUDIT_STATUS_NORMAL);
        when(sysUserMapper.selectOne(any())).thenReturn(owner);
        when(kbBookMapper.selectOne(any())).thenReturn(book);

        DocNode rootDoc = node(1L, 0L, DocConstants.NODE_TYPE_DOC, "intro", "Intro", 0, 1, true, null);
        DocNode group = node(2L, 0L, DocConstants.NODE_TYPE_GROUP, "core", "Core", 10, 1, false, null);
        DocNode childDoc = node(21L, 2L, DocConstants.NODE_TYPE_DOC, "di", "Dependency Injection", 0, 2, true, null);
        DocNode link = node(22L, 2L, DocConstants.NODE_TYPE_LINK, "ext", "Spring", 10, 2, false, "https://spring.io");
        DocNode siblingDoc = node(3L, 0L, DocConstants.NODE_TYPE_DOC, "deploy", "Deploy", 20, 1, true, null);
        DocNode draftDoc = node(4L, 0L, DocConstants.NODE_TYPE_DOC, "wip", "WIP", 30, 1, false, null);

        when(docNodeMapper.selectList(any())).thenReturn(List.of(rootDoc, group, childDoc, link, siblingDoc, draftDoc));
        when(docNodeMapper.selectOne(any()))
                .thenReturn(childDoc)
                .thenReturn(rootDoc)
                .thenReturn(siblingDoc);

        when(docContentMapper.selectById(21L)).thenReturn(DocContent.builder()
                .docId(21L)
                .bookId(100L)
                .publishedContent("## Overview\n\nHello DI")
                .publishedTocJson("[{\"id\":\"overview\",\"title\":\"Overview\",\"level\":2}]")
                .build());
        when(docContentMapper.selectById(1L)).thenReturn(DocContent.builder()
                .docId(1L)
                .bookId(100L)
                .publishedContent("# Intro")
                .publishedTocJson("[]")
                .build());
        when(docContentMapper.selectById(3L)).thenReturn(DocContent.builder()
                .docId(3L)
                .bookId(100L)
                .publishedContent("# Deploy")
                .publishedTocJson(null)
                .build());

        PublicDocDetailVO middle = publicReaderService.getDocDetail("alice", "spring-notes", "di", null, null);
        assertThat(middle.getContent()).isEqualTo("## Overview\n\nHello DI");
        assertThat(middle.getToc()).extracting(TocItemVO::getId).containsExactly("overview");
        assertThat(middle.getBreadcrumbs()).extracting(DocBreadcrumbVO::getTitle).containsExactly("Core", "Dependency Injection");
        assertThat(middle.getBreadcrumbs()).extracting(DocBreadcrumbVO::isReadable).containsExactly(false, true);
        assertThat(middle.getPrevDoc().getSlug()).isEqualTo("intro");
        assertThat(middle.getNextDoc().getSlug()).isEqualTo("deploy");

        PublicDocDetailVO first = publicReaderService.getDocDetail("alice", "spring-notes", "intro", null, null);
        assertThat(first.getPrevDoc()).isNull();
        assertThat(first.getNextDoc().getSlug()).isEqualTo("di");

        PublicDocDetailVO last = publicReaderService.getDocDetail("alice", "spring-notes", "deploy", null, null);
        assertThat(last.getPrevDoc().getSlug()).isEqualTo("di");
        assertThat(last.getNextDoc()).isNull();
    }

    @Test
    void passwordBookEnforcesTeaserPayloadWithoutTokenAcceptsValidTokenAndRejectsStaleVersion() {
        KbBook passwordBook = KbBook.builder()
                .id(200L)
                .ownerId(1L)
                .slug("secret-kb")
                .name("Secret KB")
                .description("Internal notes")
                .coverUrl("https://cdn.example.com/cover.png")
                .category(KbConstants.CATEGORY_TECH)
                .visibility(KbConstants.VISIBILITY_PASSWORD)
                .accessPasswordHash(BCrypt.hashpw("correct-pass"))
                .passwordVersion(2)
                .auditStatus(KbConstants.AUDIT_STATUS_NORMAL)
                .likeCount(0)
                .starCount(0)
                .viewCount(0L)
                .deletedTs(0L)
                .build();
        when(sysUserMapper.selectOne(any())).thenReturn(owner);
        when(kbBookMapper.selectOne(any())).thenReturn(passwordBook);

        // Missing token -> 40302 + sanitized teaser
        assertThatThrownBy(() -> publicReaderService.getBookReader("alice", "secret-kb", 2L, null))
                .isInstanceOf(BizException.class)
                .satisfies(throwable -> {
                    BizException ex = (BizException) throwable;
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.BOOK_PASSWORD_REQUIRED);
                    assertThat(ex.getMessage()).isEqualTo("请输入知识库访问密码");
                    assertThat(ex.getData()).isInstanceOf(BookPasswordTeaserVO.class);
                    BookPasswordTeaserVO teaser = (BookPasswordTeaserVO) ex.getData();
                    assertThat(teaser.getBookId()).isEqualTo("200");
                    assertThat(teaser.getSlug()).isEqualTo("secret-kb");
                    assertThat(teaser.getName()).isEqualTo("Secret KB");
                    assertThat(teaser.getOwnerUsername()).isEqualTo("alice");
                    String json = JsonMapper.builder().build().writeValueAsString(teaser);
                    assertThat(json).doesNotContain("accessPasswordHash");
                    assertThat(json).doesNotContain("correct-pass");
                });

        // Stale passwordVersion -> 40302 + teaser on doc endpoint too
        String staleToken = jwtTokenService.createBookAccessToken(200L, 1);
        assertThatThrownBy(() -> publicReaderService.getDocDetail("alice", "secret-kb", "doc-1", 2L, staleToken))
                .isInstanceOf(BizException.class)
                .satisfies(throwable -> {
                    BizException ex = (BizException) throwable;
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.BOOK_PASSWORD_REQUIRED);
                    assertThat(ex.getData()).isInstanceOf(BookPasswordTeaserVO.class);
                });

        // Valid token -> passes
        String validToken = jwtTokenService.createBookAccessToken(200L, 2);
        when(docNodeMapper.selectList(any())).thenReturn(List.of());
        when(kbInteractionMapper.selectList(any())).thenReturn(List.of());

        PublicBookReaderVO reader = publicReaderService.getBookReader("alice", "secret-kb", 2L, validToken);
        assertThat(reader.getBook().getId()).isEqualTo("200");
        assertThat(reader.getFirstDocSlug()).isNull();
        assertThat(reader.getBook().getDocCount()).isZero();
    }

    @Test
    void verifyPasswordEnforcesRateLimitRejectsWrongPasswordAndIssuesBoundToken() {
        KbBook passwordBook = KbBook.builder()
                .id(200L)
                .ownerId(1L)
                .slug("secret-kb")
                .name("Secret KB")
                .visibility(KbConstants.VISIBILITY_PASSWORD)
                .accessPasswordHash(BCrypt.hashpw("right123"))
                .passwordVersion(3)
                .auditStatus(KbConstants.AUDIT_STATUS_NORMAL)
                .deletedTs(0L)
                .build();
        when(sysUserMapper.selectOne(any())).thenReturn(owner);
        when(kbBookMapper.selectOne(any())).thenReturn(passwordBook);

        // Wrong password -> 40001
        assertThatThrownBy(() -> publicReaderService.verifyPassword(
                "alice", "secret-kb", new VerifyBookPasswordRequest("wrong"), "127.0.0.1"
        ))
                .isInstanceOf(BizException.class)
                .satisfies(throwable -> {
                    BizException ex = (BizException) throwable;
                    assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.BAD_REQUEST);
                    assertThat(ex.getMessage()).isEqualTo("访问密码错误");
                });

        // Right password -> issues token bound to bookId=200 & passwordVersion=3
        VerifyBookPasswordVO vo = publicReaderService.verifyPassword(
                "alice", "secret-kb", new VerifyBookPasswordRequest("right123"), "127.0.0.1"
        );
        assertThat(vo.getExpiresIn()).isEqualTo(86400L);
        JwtTokenService.BookAccessClaims claims = jwtTokenService.parseBookAccessToken(vo.getBookAccessToken());
        assertThat(claims.bookId()).isEqualTo(200L);
        assertThat(claims.passwordVersion()).isEqualTo(3);

        // Rate limited -> 42901
        doThrow(new BizException(ErrorCode.TOO_MANY_REQUESTS))
                .when(rateLimitService)
                .checkAndConsume("book:pwd:127.0.0.1:alice:secret-kb", 5, 60);
        assertThatThrownBy(() -> publicReaderService.verifyPassword(
                "Alice", "SECRET-KB", new VerifyBookPasswordRequest("right123"), "127.0.0.1"
        ))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    @Test
    void unpublishedDocAndNonDocReturn404AndTakedownBookAllowsOwnerOnly() {
        KbBook publicBook = publicBook(100L, 1L, "spring-notes", KbConstants.AUDIT_STATUS_NORMAL);
        when(sysUserMapper.selectOne(any())).thenReturn(owner);
        when(kbBookMapper.selectOne(any())).thenReturn(publicBook);

        DocNode unpublished = node(10L, 0L, DocConstants.NODE_TYPE_DOC, "draft", "Draft", 0, 1, false, null);
        when(docNodeMapper.selectOne(any())).thenReturn(unpublished);
        assertThatThrownBy(() -> publicReaderService.getDocDetail("alice", "spring-notes", "draft", 1L, null))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);

        DocNode groupNode = node(11L, 0L, DocConstants.NODE_TYPE_GROUP, "section", "Section", 0, 1, true, null);
        when(docNodeMapper.selectOne(any())).thenReturn(groupNode);
        assertThatThrownBy(() -> publicReaderService.getDocDetail("alice", "spring-notes", "section", 1L, null))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);

        // Takedown book: non-owner -> 40401, owner -> readable
        KbBook takedownBook = publicBook(101L, 1L, "bad-kb", KbConstants.AUDIT_STATUS_TAKEDOWN);
        when(kbBookMapper.selectOne(any())).thenReturn(takedownBook);

        assertThatThrownBy(() -> publicReaderService.getBookReader("alice", "bad-kb", 2L, null))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);

        when(docNodeMapper.selectList(any())).thenReturn(List.of());
        when(kbInteractionMapper.selectList(any())).thenReturn(List.of());
        PublicBookReaderVO ownerView = publicReaderService.getBookReader("alice", "bad-kb", 1L, null);
        assertThat(ownerView.getBook().isOwner()).isTrue();
    }

    @Test
    void readerCacheEvictsOnEventsAndGracefullyFallsBackOnRedisFailure() {
        readerCacheService.onDocPublished(new DocPublishedEvent(100L, 200L));
        verify(redisTemplate).delete("reader:tree:100");
        verify(redisTemplate).delete("reader:doc:200");

        readerCacheService.onDocDeleted(new DocDeletedEvent(101L, 201L));
        verify(redisTemplate).delete("reader:tree:101");
        verify(redisTemplate).delete("reader:doc:201");

        readerCacheService.onBookTreeChanged(new BookTreeChangedEvent(102L));
        verify(redisTemplate).delete("reader:tree:102");

        // Cache hit on empty tree JSON skips loader
        when(valueOperations.get("reader:tree:300")).thenReturn("[]");
        AtomicInteger calls = new AtomicInteger();
        List<PublicDocTreeNodeVO> cachedEmpty = readerCacheService.getOrLoadTree(300L, () -> {
            calls.incrementAndGet();
            return List.of();
        });
        assertThat(cachedEmpty).isEmpty();
        assertThat(calls.get()).isZero();

        // Cache miss writes JSON with 5 min TTL
        when(valueOperations.get("reader:doc:400")).thenReturn(null);
        ReaderCacheService.CachedDocContent loaded = readerCacheService.getOrLoadDocContent(
                400L,
                () -> new ReaderCacheService.CachedDocContent("## Hi", List.of(new TocItemVO("hi", "Hi", 2)))
        );
        assertThat(loaded.content()).isEqualTo("## Hi");
        verify(valueOperations).set(eq("reader:doc:400"), any(String.class), eq(Duration.ofMinutes(5)));

        // Redis outage degrades gracefully without throwing
        when(valueOperations.get("reader:doc:500")).thenThrow(new RedisConnectionFailureException("down"));
        doThrow(new RedisConnectionFailureException("down"))
                .when(valueOperations)
                .set(eq("reader:doc:500"), any(String.class), any(Duration.class));
        ReaderCacheService.CachedDocContent fallback = readerCacheService.getOrLoadDocContent(
                500L,
                () -> new ReaderCacheService.CachedDocContent("fallback", List.of())
        );
        assertThat(fallback.content()).isEqualTo("fallback");

        when(redisTemplate.delete("reader:tree:999")).thenThrow(new RedisConnectionFailureException("down"));
        readerCacheService.evictTree(999L);
        verify(redisTemplate, never()).delete("reader:doc:999");
    }

    private KbBook publicBook(Long id, Long ownerId, String slug, String auditStatus) {
        return KbBook.builder()
                .id(id)
                .ownerId(ownerId)
                .slug(slug)
                .name("Spring Notes")
                .description("Guide")
                .coverUrl("")
                .category(KbConstants.CATEGORY_TECH)
                .visibility(KbConstants.VISIBILITY_PUBLIC)
                .auditStatus(auditStatus)
                .likeCount(3)
                .starCount(5)
                .viewCount(10L)
                .deletedTs(0L)
                .updatedAt(LocalDateTime.of(2026, 12, 26, 12, 0))
                .build();
    }

    private DocNode node(
            Long id,
            Long parentId,
            String nodeType,
            String slug,
            String title,
            int sortOrder,
            int depth,
            boolean isPublished,
            String externalUrl
    ) {
        return DocNode.builder()
                .id(id)
                .bookId(100L)
                .parentId(parentId)
                .nodeType(nodeType)
                .slug(slug)
                .title(title)
                .externalUrl(externalUrl)
                .sortOrder(sortOrder)
                .depth(depth)
                .isPublished(isPublished)
                .currentVersionNo(isPublished ? 1 : 0)
                .wordCount(isPublished ? 42 : 0)
                .deletedTs(0L)
                .build();
    }
}
