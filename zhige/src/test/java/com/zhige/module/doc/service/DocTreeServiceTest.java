package com.zhige.module.doc.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.dto.CreateDocNodeRequest;
import com.zhige.module.doc.dto.MoveDocNodeRequest;
import com.zhige.module.doc.dto.UpdateDocNodeRequest;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.event.AfterCommitExecutor;
import com.zhige.module.doc.event.BookTreeChangedEvent;
import com.zhige.module.doc.event.DocDeletedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.vo.DocTreeNodeVO;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.service.KbAccessService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.web.MockMultipartFile;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocTreeServiceTest {

    @Mock
    private DocNodeMapper docNodeMapper;

    @Mock
    private DocContentMapper docContentMapper;

    @Mock
    private KbAccessService kbAccessService;

    @Mock
    private AfterCommitExecutor afterCommitExecutor;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private DocTreeService docTreeService;

    private KbBook book;

    @BeforeAll
    static void initTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), DocNode.class);
    }

    @BeforeEach
    void setUp() {
        book = KbBook.builder().id(100L).ownerId(1L).deletedTs(0L).build();
        when(kbAccessService.requireActiveBook(100L)).thenReturn(book);
        lenient().doAnswer(inv -> {
            Runnable action = inv.getArgument(0);
            action.run();
            return null;
        }).when(afterCommitExecutor).execute(any(Runnable.class));
    }

    @Test
    void getTreeUsesDocNodeOnlyBuildsNestedOrderAndSerializesIsPublished() {
        DocNode rootB = node(2L, 0L, "DOC", 20, 1, true);
        DocNode rootA = node(1L, 0L, "GROUP", 10, 1, false);
        DocNode childA2 = node(4L, 1L, "DOC", 20, 2, false);
        DocNode childA1 = node(3L, 1L, "LINK", 10, 2, false);
        when(docNodeMapper.selectList(any())).thenReturn(List.of(rootB, childA2, rootA, childA1));

        List<DocTreeNodeVO> tree = docTreeService.getTree(1L, 100L);

        verifyNoInteractions(docContentMapper);
        assertThat(tree).extracting(DocTreeNodeVO::getId).containsExactly("1", "2");
        assertThat(tree.get(0).getChildren()).extracting(DocTreeNodeVO::getId).containsExactly("3", "4");

        String json = JsonMapper.builder().build().writeValueAsString(tree.get(1));
        assertThat(json).contains("\"isPublished\":true");
    }

    @Test
    void createNodeRejectsLinkParentAndDepthGreaterThanFour() {
        DocNode linkParent = node(10L, 0L, "LINK", 0, 1, false);
        when(docNodeMapper.selectOne(any())).thenReturn(linkParent);

        CreateDocNodeRequest underLink = new CreateDocNodeRequest("10", "DOC", "Child", null, null);
        assertThatThrownBy(() -> docTreeService.createNode(1L, 100L, underLink))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        DocNode level4Parent = node(40L, 30L, "DOC", 0, 4, false);
        when(docNodeMapper.selectOne(any())).thenReturn(level4Parent);

        CreateDocNodeRequest level5 = new CreateDocNodeRequest("40", "DOC", "Too Deep", null, null);
        assertThatThrownBy(() -> docTreeService.createNode(1L, 100L, level5))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(docNodeMapper, never()).insert(any(DocNode.class));
        verify(docContentMapper, never()).insert(any(DocContent.class));
    }

    @Test
    void createNodeInsertsDocContentForDocOnlyAndAutoGeneratesSlug() {
        when(docNodeMapper.selectCount(any())).thenReturn(0L);
        when(docNodeMapper.selectList(any())).thenReturn(List.of(node(9L, 0L, "DOC", 20, 1, false)));
        doAnswer(inv -> {
            DocNode n = inv.getArgument(0);
            n.setId(500L);
            return 1;
        }).when(docNodeMapper).insert(any(DocNode.class));

        DocTreeNodeVO docVo = docTreeService.createNode(
                1L, 100L, new CreateDocNodeRequest("0", "DOC", "Intro Guide", null, null)
        );

        assertThat(docVo.getId()).isEqualTo("500");
        assertThat(docVo.getSlug()).startsWith("doc-");
        assertThat(docVo.getSortOrder()).isEqualTo(30);
        assertThat(docVo.isPublished()).isFalse();
        assertThat(docVo.isHasUnpublishedChanges()).isTrue();

        ArgumentCaptor<DocContent> contentCaptor = ArgumentCaptor.forClass(DocContent.class);
        verify(docContentMapper).insert(contentCaptor.capture());
        assertThat(contentCaptor.getValue().getDocId()).isEqualTo(500L);
        assertThat(contentCaptor.getValue().getBookId()).isEqualTo(100L);
        assertThat(contentCaptor.getValue().getDraftContent()).isEqualTo("# Intro Guide\n\n");
        assertThat(contentCaptor.getValue().getPublishedContent()).isNull();

        // GROUP must not insert doc_content
        DocTreeNodeVO groupVo = docTreeService.createNode(
                1L, 100L, new CreateDocNodeRequest(null, "GROUP", "Section", "section-1", null)
        );
        assertThat(groupVo.isHasUnpublishedChanges()).isFalse();
        verify(docContentMapper).insert(any(DocContent.class));
        verify(eventPublisher, times(2)).publishEvent(new BookTreeChangedEvent(100L));
    }

    @Test
    void createLinkNodeValidatesHttpUrlAndSkipsDocContent() {
        assertThatThrownBy(() -> docTreeService.createNode(
                1L, 100L, new CreateDocNodeRequest("0", "LINK", "Bad", null, "javascript:alert(1)")
        ))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        when(docNodeMapper.selectCount(any())).thenReturn(0L);
        when(docNodeMapper.selectList(any())).thenReturn(List.of());
        doAnswer(inv -> {
            DocNode n = inv.getArgument(0);
            n.setId(600L);
            return 1;
        }).when(docNodeMapper).insert(any(DocNode.class));

        DocTreeNodeVO linkVo = docTreeService.createNode(
                1L, 100L, new CreateDocNodeRequest("0", "LINK", "Docs", "docs-link", "https://example.com")
        );
        assertThat(linkVo.getExternalUrl()).isEqualTo("https://example.com");
        verify(docContentMapper, never()).insert(any(DocContent.class));
    }

    @Test
    void updateNodeValidatesDuplicateSlugAndLinkUrl() {
        DocNode link = node(10L, 0L, "LINK", 0, 1, false);
        link.setExternalUrl("https://old.example.com");
        when(docNodeMapper.selectOne(any())).thenReturn(link);
        when(docNodeMapper.selectCount(any())).thenReturn(1L);

        assertThatThrownBy(() -> docTreeService.updateNode(
                1L, 100L, 10L, new UpdateDocNodeRequest("New", "taken-slug", "https://new.example.com")
        ))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        assertThatThrownBy(() -> docTreeService.updateNode(
                1L, 100L, 10L, new UpdateDocNodeRequest("New", null, "ftp://bad.example.com")
        ))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void moveNodeRejectsSelfCycleDescendantCycleAndLinkTargetParent() {
        DocNode a = node(1L, 0L, "GROUP", 0, 1, false);
        DocNode b = node(2L, 1L, "DOC", 0, 2, false);
        DocNode c = node(3L, 2L, "DOC", 0, 3, false);
        DocNode link = node(4L, 0L, "LINK", 10, 1, false);
        when(docNodeMapper.selectList(any())).thenReturn(List.of(a, b, c, link));

        // Self-cycle
        assertThatThrownBy(() -> docTreeService.moveNode(1L, 100L, 1L, new MoveDocNodeRequest("1", 0)))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        // Descendant-cycle (1 -> under 3)
        assertThatThrownBy(() -> docTreeService.moveNode(1L, 100L, 1L, new MoveDocNodeRequest("3", 0)))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        // LINK target parent
        assertThatThrownBy(() -> docTreeService.moveNode(1L, 100L, 3L, new MoveDocNodeRequest("4", 0)))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(docNodeMapper, never()).updateById(any(DocNode.class));
    }

    @Test
    void moveNodeAllowsDepthFourBoundaryAndRejectsDepthFive() {
        DocNode p1 = node(10L, 0L, "GROUP", 0, 1, false);
        DocNode p2 = node(20L, 10L, "GROUP", 0, 2, false);

        // Subtree rooted at 30 has maxRelativeDepth = 1 (30 -> 31)
        DocNode m1 = node(30L, 0L, "DOC", 10, 1, false);
        DocNode m2 = node(31L, 30L, "DOC", 0, 2, false);
        // Deeper subtree rooted at 40 has maxRelativeDepth = 2 (40 -> 41 -> 42)
        DocNode d1 = node(40L, 0L, "GROUP", 20, 1, false);
        DocNode d2 = node(41L, 40L, "DOC", 0, 2, false);
        DocNode d3 = node(42L, 41L, "DOC", 0, 3, false);

        when(docNodeMapper.selectList(any())).thenReturn(List.of(p1, p2, m1, m2, d1, d2, d3));

        // Moving d1 (height 2) under p2 (depth 2) -> max depth 5 -> REJECT
        assertThatThrownBy(() -> docTreeService.moveNode(1L, 100L, 40L, new MoveDocNodeRequest("20", 0)))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        // Moving m1 (height 1) under p2 (depth 2) -> new depths 3 and 4 -> SUCCEED
        List<DocTreeNodeVO> tree = docTreeService.moveNode(1L, 100L, 30L, new MoveDocNodeRequest("20", 0));

        assertThat(m1.getParentId()).isEqualTo(20L);
        assertThat(m1.getDepth()).isEqualTo(3);
        assertThat(m2.getDepth()).isEqualTo(4);
        assertThat(m1.getSortOrder()).isEqualTo(0);
        // Old root siblings (p1, d1) re-indexed cleanly
        assertThat(p1.getSortOrder()).isEqualTo(0);
        assertThat(d1.getSortOrder()).isEqualTo(10);

        DocTreeNodeVO movedRoot = tree.getFirst().getChildren().getFirst().getChildren().getFirst();
        assertThat(movedRoot.getId()).isEqualTo("30");
        assertThat(movedRoot.getDepth()).isEqualTo(3);
        assertThat(movedRoot.getChildren().getFirst().getDepth()).isEqualTo(4);
        verify(eventPublisher).publishEvent(new BookTreeChangedEvent(100L));
    }

    @Test
    void moveNodeReordersSiblingsWithinSameParent() {
        DocNode n1 = node(1L, 0L, "DOC", 0, 1, false);
        DocNode n2 = node(2L, 0L, "DOC", 10, 1, false);
        DocNode n3 = node(3L, 0L, "DOC", 20, 1, false);
        when(docNodeMapper.selectList(any())).thenReturn(new ArrayList<>(List.of(n1, n2, n3)));

        // Move n3 to index 0
        List<DocTreeNodeVO> tree = docTreeService.moveNode(1L, 100L, 3L, new MoveDocNodeRequest("0", 0));

        assertThat(tree).extracting(DocTreeNodeVO::getId).containsExactly("3", "1", "2");
        assertThat(n3.getSortOrder()).isEqualTo(0);
        assertThat(n1.getSortOrder()).isEqualTo(10);
        assertThat(n2.getSortOrder()).isEqualTo(20);
    }

    @Test
    void deleteNodeMarksRootDirectAndActiveDescendantsCascadeWithIdenticalTimestamp() {
        DocNode root = node(1L, 0L, "GROUP", 0, 1, false);
        DocNode child1 = node(2L, 1L, "DOC", 0, 2, false);
        DocNode grandChild = node(3L, 2L, "DOC", 0, 3, false);
        DocNode unrelated = node(4L, 0L, "DOC", 10, 1, false);
        when(docNodeMapper.selectList(any())).thenReturn(List.of(root, child1, grandChild, unrelated));

        long before = System.currentTimeMillis();
        docTreeService.deleteNode(1L, 100L, 1L);
        long after = System.currentTimeMillis();

        ArgumentCaptor<DocNode> patchCaptor = ArgumentCaptor.forClass(DocNode.class);
        verify(docNodeMapper, org.mockito.Mockito.times(2)).update(patchCaptor.capture(), any());

        List<DocNode> patches = patchCaptor.getAllValues();
        DocNode directPatch = patches.get(0);
        DocNode cascadePatch = patches.get(1);

        assertThat(directPatch.getDeleteSource()).isEqualTo(DocConstants.DELETE_SOURCE_DIRECT);
        assertThat(cascadePatch.getDeleteSource()).isEqualTo(DocConstants.DELETE_SOURCE_CASCADE);
        assertThat(directPatch.getDeletedTs()).isBetween(before, after);
        assertThat(cascadePatch.getDeletedTs()).isEqualTo(directPatch.getDeletedTs());

        ArgumentCaptor<Object> eventCaptor = ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, times(2)).publishEvent(eventCaptor.capture());
        assertThat(eventCaptor.getAllValues())
                .containsExactly(new DocDeletedEvent(100L, 2L), new DocDeletedEvent(100L, 3L));
    }

    @Test
    void deleteLeafNodeOnlyIssuesDirectUpdate() {
        DocNode leaf = node(10L, 0L, "DOC", 0, 1, false);
        when(docNodeMapper.selectList(any())).thenReturn(List.of(leaf));

        docTreeService.deleteNode(1L, 100L, 10L);

        ArgumentCaptor<DocNode> patchCaptor = ArgumentCaptor.forClass(DocNode.class);
        verify(docNodeMapper).update(patchCaptor.capture(), any());
        assertThat(patchCaptor.getValue().getDeleteSource()).isEqualTo(DocConstants.DELETE_SOURCE_DIRECT);
        verify(eventPublisher).publishEvent(new DocDeletedEvent(100L, 10L));
    }

    @Test
    void deleteLinkNodePublishesBookTreeChangedEvent() {
        DocNode link = node(20L, 0L, DocConstants.NODE_TYPE_LINK, 0, 1, false);
        when(docNodeMapper.selectList(any())).thenReturn(List.of(link));

        docTreeService.deleteNode(1L, 100L, 20L);

        verify(eventPublisher).publishEvent(new BookTreeChangedEvent(100L));
    }

    @Test
    void importMarkdownExtractsFirstH1OutsideCodeBlocksAndStripsBom() {
        when(docNodeMapper.selectCount(any())).thenReturn(0L);
        when(docNodeMapper.selectList(any())).thenReturn(List.of());
        doAnswer(inv -> {
            DocNode n = inv.getArgument(0);
            n.setId(701L);
            return 1;
        }).when(docNodeMapper).insert(any(DocNode.class));

        String md = "\uFEFF```bash\n# Not a title\n```\n\n# Spring Boot 4 指南\n\n正文内容。";
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "fallback-name.md",
                "text/markdown",
                md.getBytes(StandardCharsets.UTF_8)
        );

        DocTreeNodeVO vo = docTreeService.importMarkdown(1L, 100L, file, "0");

        assertThat(vo.getId()).isEqualTo("701");
        assertThat(vo.getTitle()).isEqualTo("Spring Boot 4 指南");
        assertThat(vo.getNodeType()).isEqualTo(DocConstants.NODE_TYPE_DOC);
        assertThat(vo.isPublished()).isFalse();
        assertThat(vo.isHasUnpublishedChanges()).isTrue();

        ArgumentCaptor<DocContent> contentCaptor = ArgumentCaptor.forClass(DocContent.class);
        verify(docContentMapper).insert(contentCaptor.capture());
        assertThat(contentCaptor.getValue().getDraftContent()).doesNotStartWith("\uFEFF");
        assertThat(contentCaptor.getValue().getPublishedContent()).isNull();
    }

    @Test
    void importMarkdownFallsBackToFilenameWhenNoH1Exists() {
        when(docNodeMapper.selectCount(any())).thenReturn(0L);
        when(docNodeMapper.selectList(any())).thenReturn(List.of());
        doAnswer(inv -> {
            DocNode n = inv.getArgument(0);
            n.setId(702L);
            return 1;
        }).when(docNodeMapper).insert(any(DocNode.class));

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "notes/My Architecture Notes.markdown",
                "text/markdown",
                "## Section Only\n\nBody text.".getBytes(StandardCharsets.UTF_8)
        );

        DocTreeNodeVO vo = docTreeService.importMarkdown(1L, 100L, file, null);

        assertThat(vo.getTitle()).isEqualTo("My Architecture Notes");
    }

    @Test
    void importMarkdownRejectsNonMarkdownAndEmptyAndOversizeFiles() {
        MockMultipartFile txtFile = new MockMultipartFile(
                "file", "readme.txt", "text/plain", "# Title".getBytes(StandardCharsets.UTF_8)
        );
        assertThatThrownBy(() -> docTreeService.importMarkdown(1L, 100L, txtFile, null))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        MockMultipartFile emptyFile = new MockMultipartFile(
                "file", "empty.md", "text/markdown", new byte[0]
        );
        assertThatThrownBy(() -> docTreeService.importMarkdown(1L, 100L, emptyFile, null))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        byte[] oversize = new byte[(int) DocConstants.MAX_MARKDOWN_IMPORT_BYTES + 1];
        MockMultipartFile bigFile = new MockMultipartFile(
                "file", "big.md", "text/markdown", oversize
        );
        assertThatThrownBy(() -> docTreeService.importMarkdown(1L, 100L, bigFile, null))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        verify(docNodeMapper, never()).insert(any(DocNode.class));
        verify(docContentMapper, never()).insert(any(DocContent.class));
    }

    @Test
    void deleteMissingNodeThrowsNotFound() {
        when(docNodeMapper.selectList(any())).thenReturn(List.of(node(1L, 0L, "DOC", 0, 1, false)));

        assertThatThrownBy(() -> docTreeService.deleteNode(1L, 100L, 999L))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
        verify(docNodeMapper, never()).update(any(), any());
    }

    private DocNode node(Long id, Long parentId, String nodeType, int sortOrder, int depth, boolean published) {
        return DocNode.builder()
                .id(id)
                .bookId(100L)
                .parentId(parentId)
                .nodeType(nodeType)
                .slug("slug-" + id)
                .title("Title " + id)
                .sortOrder(sortOrder)
                .depth(depth)
                .isPublished(published)
                .hasUnpublishedChanges(!published && DocConstants.NODE_TYPE_DOC.equals(nodeType))
                .currentVersionNo(published ? 1 : 0)
                .wordCount(0)
                .deletedTs(0L)
                .build();
    }
}
