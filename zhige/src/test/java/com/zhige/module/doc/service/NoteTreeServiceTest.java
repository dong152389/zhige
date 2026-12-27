package com.zhige.module.doc.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.dto.CreateDocNodeRequest;
import com.zhige.module.doc.dto.MoveDocNodeRequest;
import com.zhige.module.doc.dto.UpdateDocNodeRequest;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.event.AfterCommitExecutor;
import com.zhige.module.doc.event.NoteDeletedEvent;
import com.zhige.module.doc.event.NotePublishedEvent;
import com.zhige.module.doc.event.TreeChangedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.vo.NoteTreeNodeVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NoteTreeServiceTest {

    @Mock
    private DocNodeMapper docNodeMapper;
    @Mock
    private DocContentMapper docContentMapper;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private NoteTreeService noteTreeService;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, DocNode.class);
        TableInfoHelper.initTableInfo(assistant, DocContent.class);
    }

    @BeforeEach
    void setUp() {
        noteTreeService = new NoteTreeService(
                docNodeMapper,
                docContentMapper,
                new AfterCommitExecutor(),
                eventPublisher
        );
    }

    @Test
    void createDocNodeSetsDefaultsCreatesContentAndFiresTreeChanged() {
        when(docNodeMapper.selectCount(any())).thenReturn(0L);
        when(docNodeMapper.selectList(any())).thenReturn(List.of());
        doAnswer(inv -> {
            DocNode n = inv.getArgument(0);
            n.setId(101L);
            return 1;
        }).when(docNodeMapper).insert(any(DocNode.class));

        CreateDocNodeRequest req = new CreateDocNodeRequest(
                "0", "DOC", "架构设计", "arch-design", null, "PRIVATE",
                "  后端架构  ", List.of("Spring", "java,", "JAVA", "效率工具")
        );
        NoteTreeNodeVO vo = noteTreeService.createNode(req);

        assertThat(vo.getId()).isEqualTo("101");
        assertThat(vo.getDepth()).isEqualTo(1);
        assertThat(vo.getSlug()).isEqualTo("arch-design");
        assertThat(vo.getVisibility()).isEqualTo("PRIVATE");
        assertThat(vo.getCategory()).isEqualTo("后端架构");
        assertThat(vo.getTags()).containsExactly("Spring", "java", "效率工具");
        assertThat(vo.isPublished()).isFalse();
        assertThat(vo.isHasUnpublishedChanges()).isTrue();
        assertThat(vo.isReadable()).isTrue();

        ArgumentCaptor<DocNode> nodeCaptor = ArgumentCaptor.forClass(DocNode.class);
        verify(docNodeMapper).insert(nodeCaptor.capture());
        assertThat(nodeCaptor.getValue().getCategory()).isEqualTo("后端架构");
        assertThat(nodeCaptor.getValue().getTags()).isEqualTo("Spring,java,效率工具");

        ArgumentCaptor<DocContent> contentCaptor = ArgumentCaptor.forClass(DocContent.class);
        verify(docContentMapper).insert(contentCaptor.capture());
        assertThat(contentCaptor.getValue().getDocId()).isEqualTo(101L);
        assertThat(contentCaptor.getValue().getDraftContent()).startsWith("# 架构设计");
        verify(eventPublisher).publishEvent(any(TreeChangedEvent.class));
    }

    @Test
    void createGroupNodeForcesEmptyCategoryAndTags() {
        when(docNodeMapper.selectCount(any())).thenReturn(0L);
        when(docNodeMapper.selectList(any())).thenReturn(List.of());
        doAnswer(inv -> {
            DocNode n = inv.getArgument(0);
            n.setId(102L);
            return 1;
        }).when(docNodeMapper).insert(any(DocNode.class));

        CreateDocNodeRequest req = new CreateDocNodeRequest(
                "0", "GROUP", "专栏", "column", null, "PUBLIC",
                "不应保存", List.of("忽略")
        );
        NoteTreeNodeVO vo = noteTreeService.createNode(req);

        assertThat(vo.getCategory()).isEmpty();
        assertThat(vo.getTags()).isEmpty();
        ArgumentCaptor<DocNode> nodeCaptor = ArgumentCaptor.forClass(DocNode.class);
        verify(docNodeMapper).insert(nodeCaptor.capture());
        assertThat(nodeCaptor.getValue().getCategory()).isEmpty();
        assertThat(nodeCaptor.getValue().getTags()).isEmpty();
    }

    @Test
    void createNodeRejectsLinkAsParentAndDepthOverflow() {
        DocNode link = DocNode.builder()
                .id(10L).parentId(0L).nodeType(DocConstants.NODE_TYPE_LINK).depth(1).deletedTs(0L).build();
        when(docNodeMapper.selectOne(any())).thenReturn(link);

        assertThatThrownBy(() -> noteTreeService.createNode(
                new CreateDocNodeRequest("10", "DOC", "Child", "child-1", null, "PUBLIC", null, null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("外链")
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.LINK_NODE_CANNOT_BE_PARENT);

        DocNode depth4 = DocNode.builder()
                .id(20L).parentId(19L).nodeType(DocConstants.NODE_TYPE_GROUP).depth(4).deletedTs(0L).build();
        when(docNodeMapper.selectOne(any())).thenReturn(depth4);

        assertThatThrownBy(() -> noteTreeService.createNode(
                new CreateDocNodeRequest("20", "DOC", "Too Deep", "too-deep", null, "PUBLIC", null, null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("4 级")
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.DOC_DEPTH_EXCEEDED);
    }

    @Test
    void importMarkdownStripsBomExtractsH1AndCreatesDraft() {
        when(docNodeMapper.selectCount(any())).thenReturn(0L);
        when(docNodeMapper.selectList(any())).thenReturn(List.of());
        doAnswer(inv -> {
            DocNode n = inv.getArgument(0);
            n.setId(202L);
            return 1;
        }).when(docNodeMapper).insert(any(DocNode.class));

        String md = "\uFEFF# Spring Boot 4 实战\n\n正文内容";
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "notes.md",
                "text/markdown",
                md.getBytes(StandardCharsets.UTF_8)
        );

        NoteTreeNodeVO vo = noteTreeService.importMarkdown(file, "0", "PRIVATE");

        assertThat(vo.getId()).isEqualTo("202");
        assertThat(vo.getTitle()).isEqualTo("Spring Boot 4 实战");
        assertThat(vo.getVisibility()).isEqualTo("PRIVATE");
        assertThat(vo.isPublished()).isFalse();

        ArgumentCaptor<DocContent> contentCaptor = ArgumentCaptor.forClass(DocContent.class);
        verify(docContentMapper).insert(contentCaptor.capture());
        assertThat(contentCaptor.getValue().getDraftContent()).startsWith("# Spring Boot 4 实战");
        verify(eventPublisher).publishEvent(any(TreeChangedEvent.class));
    }

    @Test
    void importMarkdownRejectsNonMarkdownExtension() {
        MockMultipartFile txt = new MockMultipartFile(
                "file", "bad.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> noteTreeService.importMarkdown(txt, "0", null))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.MARKDOWN_FILE_TYPE_UNSUPPORTED);
        verify(docNodeMapper, never()).insert(any(DocNode.class));
    }

    @Test
    void updatePublishedDocFiresTreeChangedAndNotePublished() {
        DocNode existing = DocNode.builder()
                .id(30L).parentId(0L).nodeType(DocConstants.NODE_TYPE_DOC)
                .slug("old-slug").title("Old").visibility("PUBLIC")
                .category("旧分类").tags("old")
                .isPublished(true).deletedTs(0L).build();
        when(docNodeMapper.selectOne(any())).thenReturn(existing);
        when(docNodeMapper.selectCount(any())).thenReturn(0L);

        NoteTreeNodeVO updated = noteTreeService.updateNode(
                30L, new UpdateDocNodeRequest(
                        "New Title", "new-slug", null, "PRIVATE",
                        "  新分类 ", List.of("Java", "java", "Redis，")
                ));

        assertThat(updated.getTitle()).isEqualTo("New Title");
        assertThat(updated.getSlug()).isEqualTo("new-slug");
        assertThat(updated.getVisibility()).isEqualTo("PRIVATE");
        assertThat(updated.getCategory()).isEqualTo("新分类");
        assertThat(updated.getTags()).containsExactly("Java", "Redis");

        ArgumentCaptor<DocNode> patchCaptor = ArgumentCaptor.forClass(DocNode.class);
        verify(docNodeMapper).updateById(patchCaptor.capture());
        assertThat(patchCaptor.getValue().getCategory()).isEqualTo("新分类");
        assertThat(patchCaptor.getValue().getTags()).isEqualTo("Java,Redis");

        verify(eventPublisher).publishEvent(any(TreeChangedEvent.class));
        verify(eventPublisher).publishEvent(new NotePublishedEvent(30L));
    }

    @Test
    void updateNodePreservesTaxonomyWhenNullAndClearsWhenEmpty() {
        DocNode existing = DocNode.builder()
                .id(31L).parentId(0L).nodeType(DocConstants.NODE_TYPE_DOC)
                .slug("keep-slug").title("Keep").visibility("PUBLIC")
                .category("后端").tags("Java,Go")
                .isPublished(false).deletedTs(0L).build();
        when(docNodeMapper.selectOne(any())).thenReturn(existing);

        NoteTreeNodeVO preserved = noteTreeService.updateNode(
                31L, new UpdateDocNodeRequest("Keep 2", null, null, null, null, null));
        assertThat(preserved.getCategory()).isEqualTo("后端");
        assertThat(preserved.getTags()).containsExactly("Java", "Go");

        NoteTreeNodeVO cleared = noteTreeService.updateNode(
                31L, new UpdateDocNodeRequest("Keep 3", null, null, null, "  ", List.of()));
        assertThat(cleared.getCategory()).isEmpty();
        assertThat(cleared.getTags()).isEmpty();
    }

    @Test
    void moveNodeRejectsCycleLinkParentAndExceedingMaxDepth() {
        DocNode g1 = node(1L, 0L, "GROUP", 1, 0);
        DocNode g2 = node(2L, 1L, "GROUP", 2, 0);
        DocNode d3 = node(3L, 2L, "DOC", 3, 0);
        DocNode link = node(4L, 0L, "LINK", 1, 10);
        DocNode deep1 = node(5L, 0L, "GROUP", 1, 20);
        DocNode deep2 = node(6L, 5L, "GROUP", 2, 0);
        DocNode deep3 = node(7L, 6L, "GROUP", 3, 0);
        when(docNodeMapper.selectList(any())).thenReturn(List.of(g1, g2, d3, link, deep1, deep2, deep3));

        // Self/descendant cycle
        assertThatThrownBy(() -> noteTreeService.moveNode(1L, new MoveDocNodeRequest("2", 0)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("自身或其子节点");

        // LINK cannot be parent
        assertThatThrownBy(() -> noteTreeService.moveNode(3L, new MoveDocNodeRequest("4", 0)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("外链");

        // Moving subtree of height 2 (g1->g2->d3) under deep3 (depth 3) => 3+1+2 = 6 > 4
        assertThatThrownBy(() -> noteTreeService.moveNode(1L, new MoveDocNodeRequest("7", 0)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("4 级");
    }

    @Test
    void moveNodeSucceedsAtExactlyDepth4AndReindexesSiblings() {
        DocNode a = node(1L, 0L, "DOC", 1, 0);
        DocNode b = node(2L, 0L, "GROUP", 1, 10);
        DocNode bChild = node(3L, 2L, "DOC", 2, 0);
        DocNode p1 = node(4L, 0L, "GROUP", 1, 20);
        DocNode p2 = node(5L, 4L, "GROUP", 2, 0);
        when(docNodeMapper.selectList(any())).thenReturn(List.of(a, b, bChild, p1, p2));

        // Move b (height 1) under p2 (depth 2) => b depth 3, bChild depth 4 (allowed!)
        List<NoteTreeNodeVO> tree = noteTreeService.moveNode(2L, new MoveDocNodeRequest("5", 0));

        assertThat(b.getParentId()).isEqualTo(5L);
        assertThat(b.getDepth()).isEqualTo(3);
        assertThat(bChild.getDepth()).isEqualTo(4);
        assertThat(a.getSortOrder()).isEqualTo(0);
        assertThat(p1.getSortOrder()).isEqualTo(10);
        assertThat(tree).hasSize(2);
        verify(eventPublisher).publishEvent(any(TreeChangedEvent.class));
    }

    @Test
    void deleteNodeMarksDirectAndCascadeAndPublishesDeletedDocEvents() {
        DocNode rootGroup = node(1L, 0L, "GROUP", 1, 0);
        DocNode childDoc = node(2L, 1L, "DOC", 2, 0);
        DocNode grandChildLink = node(3L, 2L, "LINK", 3, 0);
        DocNode unrelated = node(4L, 0L, "DOC", 1, 10);
        when(docNodeMapper.selectList(any())).thenReturn(List.of(rootGroup, childDoc, grandChildLink, unrelated));

        noteTreeService.deleteNode(1L);

        ArgumentCaptor<DocNode> patchCaptor = ArgumentCaptor.forClass(DocNode.class);
        verify(docNodeMapper, org.mockito.Mockito.times(2)).update(patchCaptor.capture(), any());
        List<DocNode> patches = patchCaptor.getAllValues();
        assertThat(patches.get(0).getDeleteSource()).isEqualTo(DocConstants.DELETE_SOURCE_DIRECT);
        assertThat(patches.get(1).getDeleteSource()).isEqualTo(DocConstants.DELETE_SOURCE_CASCADE);
        assertThat(patches.get(0).getDeletedTs()).isEqualTo(patches.get(1).getDeletedTs());

        verify(eventPublisher).publishEvent(any(TreeChangedEvent.class));
        verify(eventPublisher).publishEvent(new NoteDeletedEvent(2L));
        verify(eventPublisher, never()).publishEvent(new NoteDeletedEvent(1L));
        verify(eventPublisher, never()).publishEvent(new NoteDeletedEvent(3L));
    }

    private DocNode node(Long id, Long parentId, String type, int depth, int sortOrder) {
        return DocNode.builder()
                .id(id)
                .parentId(parentId)
                .nodeType(type)
                .slug("s-" + id)
                .title("T" + id)
                .visibility("PUBLIC")
                .depth(depth)
                .sortOrder(sortOrder)
                .isPublished(false)
                .deletedTs(0L)
                .build();
    }
}
