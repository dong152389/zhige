package com.zhige.module.doc.service;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.vo.NoteDetailVO;
import com.zhige.module.doc.vo.NoteTaxonomiesVO;
import com.zhige.module.doc.vo.NoteTreeNodeVO;
import com.zhige.module.doc.vo.TocItemVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NoteReaderServiceTest {

    @Mock
    private DocNodeMapper docNodeMapper;
    @Mock
    private DocContentMapper docContentMapper;
    @Mock
    private ReaderCacheService readerCacheService;

    private NoteReaderService noteReaderService;

    @BeforeEach
    void setUp() {
        noteReaderService = new NoteReaderService(docNodeMapper, docContentMapper, readerCacheService);
        lenient().when(readerCacheService.getOrLoadPublicTree(any())).thenAnswer(inv -> {
            Supplier<List<NoteTreeNodeVO>> loader = inv.getArgument(0);
            return loader.get();
        });
        lenient().when(readerCacheService.getOrLoadDocContent(any(), any())).thenAnswer(inv -> {
            Supplier<ReaderCacheService.CachedDocContent> loader = inv.getArgument(1);
            return loader.get();
        });
    }

    @Test
    void anonymousTreeFiltersOutPrivateDraftAndEmptyGroups() {
        DocNode emptyGroup = node(1L, 0L, "GROUP", "PUBLIC", true, 0);
        DocNode activeGroup = node(2L, 0L, "GROUP", "PUBLIC", false, 10);
        DocNode pubDoc = node(3L, 2L, "DOC", "PUBLIC", true, 0);
        DocNode privDoc = node(4L, 2L, "DOC", "PRIVATE", true, 10);
        DocNode draftDoc = node(5L, 2L, "DOC", "PUBLIC", false, 20);
        DocNode parentDraftWithPubChild = node(6L, 0L, "DOC", "PUBLIC", false, 20);
        DocNode nestedPub = node(7L, 6L, "DOC", "PUBLIC", true, 0);
        DocNode link = node(8L, 0L, "LINK", "PUBLIC", false, 30);

        when(docNodeMapper.selectList(any())).thenReturn(List.of(
                emptyGroup, activeGroup, pubDoc, privDoc, draftDoc, parentDraftWithPubChild, nestedPub, link
        ));

        List<NoteTreeNodeVO> anonTree = noteReaderService.getTree(false);

        assertThat(anonTree).extracting(NoteTreeNodeVO::getId).containsExactly("2", "6", "8");
        assertThat(anonTree.get(0).getChildren()).extracting(NoteTreeNodeVO::getId).containsExactly("3");
        assertThat(anonTree.get(0).isReadable()).isFalse();
        assertThat(anonTree.get(0).getChildren().get(0).isReadable()).isTrue();
        // Draft parent kept only as container (not readable)
        assertThat(anonTree.get(1).isReadable()).isFalse();
        assertThat(anonTree.get(1).getChildren()).extracting(NoteTreeNodeVO::getId).containsExactly("7");
        verify(docContentMapper, never()).selectById(any());
    }

    @Test
    void authenticatedTreeShowsAllNodesAndMarksAllDocsReadable() {
        DocNode emptyGroup = node(1L, 0L, "GROUP", "PUBLIC", false, 0);
        DocNode privDoc = node(2L, 1L, "DOC", "PRIVATE", false, 0);
        when(docNodeMapper.selectList(any())).thenReturn(List.of(emptyGroup, privDoc));

        List<NoteTreeNodeVO> ownerTree = noteReaderService.getTree(true);

        assertThat(ownerTree).hasSize(1);
        assertThat(ownerTree.get(0).getChildren()).hasSize(1);
        assertThat(ownerTree.get(0).getChildren().get(0).isReadable()).isTrue();
        verify(readerCacheService, never()).getOrLoadPublicTree(any());
    }

    @Test
    void anonymousBlockedFromPrivateAndDraftNotesWith40406() {
        DocNode privatePublished = node(10L, 0L, "DOC", "PRIVATE", true, 0);
        when(docNodeMapper.selectOne(any())).thenReturn(privatePublished);

        assertThatThrownBy(() -> noteReaderService.getNoteBySlug("secret", false))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.DOC_NOT_FOUND);

        DocNode publicDraft = node(11L, 0L, "DOC", "PUBLIC", false, 0);
        when(docNodeMapper.selectOne(any())).thenReturn(publicDraft);

        assertThatThrownBy(() -> noteReaderService.getNoteBySlug("draft", false))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.DOC_NOT_FOUND);
    }

    @Test
    void authenticatedReadsUnpublishedDraftWithLiveTocAndBreadcrumbs() {
        DocNode group = node(1L, 0L, "GROUP", "PUBLIC", false, 0);
        DocNode draft = node(2L, 1L, "DOC", "PRIVATE", false, 0);
        DocNode nextPub = node(3L, 1L, "DOC", "PUBLIC", true, 10);

        when(docNodeMapper.selectOne(any())).thenReturn(draft);
        when(docNodeMapper.selectList(any())).thenReturn(List.of(group, draft, nextPub));
        when(docContentMapper.selectById(2L)).thenReturn(DocContent.builder()
                .docId(2L)
                .draftContent("# 标题\n\n## 背景\n内容\n\n### 细节\n更多内容")
                .build());

        NoteDetailVO detail = noteReaderService.getNoteBySlug("s-2", true);

        assertThat(detail.getId()).isEqualTo("2");
        assertThat(detail.getVisibility()).isEqualTo("PRIVATE");
        assertThat(detail.isPublished()).isFalse();
        assertThat(detail.getToc()).extracting(TocItemVO::getTitle).containsExactly("背景", "细节");
        assertThat(detail.getBreadcrumbs()).hasSize(2);
        assertThat(detail.getPrevDoc()).isNull();
        assertThat(detail.getNextDoc()).isNotNull();
        assertThat(detail.getNextDoc().getSlug()).isEqualTo("s-3");
        verify(readerCacheService, never()).getOrLoadDocContent(eq(2L), any());
    }

    @Test
    void dfsPrevNextNavigatesWithinTopLevelGroupAndStopsAtGroupBoundaries() {
        DocNode devToolsGroup = node(10L, 0L, "GROUP", "PUBLIC", false, 0, 1);
        DocNode devToolsLastDoc = node(11L, 10L, "DOC", "PUBLIC", true, 0, 2);

        DocNode javaWebGroup = node(1L, 0L, "GROUP", "PUBLIC", false, 10, 1);
        DocNode mavenSubGroup = node(2L, 1L, "GROUP", "PUBLIC", false, 0, 2);
        DocNode mavenDoc = node(3L, 2L, "DOC", "PUBLIC", true, 0, 3);
        DocNode springSubGroup = node(4L, 1L, "GROUP", "PUBLIC", false, 10, 2);
        DocNode springDoc = node(5L, 4L, "DOC", "PUBLIC", true, 0, 3);

        DocNode standaloneDoc = node(6L, 0L, "DOC", "PUBLIC", true, 20, 1);

        List<DocNode> allNodes = List.of(
                devToolsGroup, devToolsLastDoc,
                javaWebGroup, mavenSubGroup, mavenDoc, springSubGroup, springDoc,
                standaloneDoc
        );
        when(docNodeMapper.selectList(any())).thenReturn(allNodes);

        // Last doc in 开发工具 must NOT jump into Java Web
        when(docNodeMapper.selectOne(any())).thenReturn(devToolsLastDoc);
        when(docContentMapper.selectById(11L)).thenReturn(DocContent.builder()
                .docId(11L)
                .publishedContent("DevTools")
                .publishedTocJson("[]")
                .build());
        NoteDetailVO devToolsDetail = noteReaderService.getNoteBySlug("s-11", false);
        assertThat(devToolsDetail.getBreadcrumbs()).extracting(b -> b.getSlug()).containsExactly("s-10", "s-11");
        assertThat(devToolsDetail.getPrevDoc()).isNull();
        assertThat(devToolsDetail.getNextDoc()).isNull();

        // First doc in Java Web (under Maven subfolder) has prevDoc=null, nextDoc=springDoc across sibling subfolder
        when(docNodeMapper.selectOne(any())).thenReturn(mavenDoc);
        when(docContentMapper.selectById(3L)).thenReturn(DocContent.builder()
                .docId(3L)
                .publishedContent("## Section\nBody")
                .publishedTocJson("[{\"id\":\"section\",\"title\":\"Section\",\"level\":2}]")
                .build());
        NoteDetailVO mavenDetail = noteReaderService.getNoteBySlug("s-3", false);
        assertThat(mavenDetail.getBreadcrumbs()).extracting(b -> b.getSlug()).containsExactly("s-1", "s-2", "s-3");
        assertThat(mavenDetail.getPrevDoc()).isNull();
        assertThat(mavenDetail.getNextDoc()).isNotNull();
        assertThat(mavenDetail.getNextDoc().getSlug()).isEqualTo("s-5");
        assertThat(mavenDetail.getToc()).hasSize(1);

        // Last doc in Java Web (under Spring subfolder) has prevDoc=mavenDoc, nextDoc=null (does NOT jump to standalone doc)
        when(docNodeMapper.selectOne(any())).thenReturn(springDoc);
        when(docContentMapper.selectById(5L)).thenReturn(DocContent.builder()
                .docId(5L)
                .publishedContent("Spring")
                .publishedTocJson("[]")
                .build());
        NoteDetailVO springDetail = noteReaderService.getNoteBySlug("s-5", false);
        assertThat(springDetail.getBreadcrumbs()).extracting(b -> b.getSlug()).containsExactly("s-1", "s-4", "s-5");
        assertThat(springDetail.getPrevDoc()).isNotNull();
        assertThat(springDetail.getPrevDoc().getSlug()).isEqualTo("s-3");
        assertThat(springDetail.getNextDoc()).isNull();
    }

    @Test
    void standaloneTopLevelDocsScopeLeafsTogetherAndParentDocsToSubtree() {
        DocNode group = node(1L, 0L, "GROUP", "PUBLIC", false, 0, 1);
        DocNode groupDoc = node(2L, 1L, "DOC", "PUBLIC", true, 0, 2);
        DocNode standalone1 = node(3L, 0L, "DOC", "PUBLIC", true, 10, 1);
        DocNode parentDoc = node(4L, 0L, "DOC", "PUBLIC", true, 20, 1);
        DocNode childDoc = node(5L, 4L, "DOC", "PUBLIC", true, 0, 2);
        DocNode standalone2 = node(6L, 0L, "DOC", "PUBLIC", true, 30, 1);

        when(docNodeMapper.selectList(any())).thenReturn(List.of(
                group, groupDoc, standalone1, parentDoc, childDoc, standalone2
        ));

        when(docNodeMapper.selectOne(any())).thenReturn(standalone1);
        when(docContentMapper.selectById(3L)).thenReturn(DocContent.builder()
                .docId(3L).publishedContent("S1").publishedTocJson("[]").build());
        NoteDetailVO s1Detail = noteReaderService.getNoteBySlug("s-3", false);
        assertThat(s1Detail.getPrevDoc()).isNull();
        assertThat(s1Detail.getNextDoc()).isNotNull();
        assertThat(s1Detail.getNextDoc().getSlug()).isEqualTo("s-6");

        when(docNodeMapper.selectOne(any())).thenReturn(standalone2);
        when(docContentMapper.selectById(6L)).thenReturn(DocContent.builder()
                .docId(6L).publishedContent("S2").publishedTocJson("[]").build());
        NoteDetailVO s2Detail = noteReaderService.getNoteBySlug("s-6", false);
        assertThat(s2Detail.getPrevDoc()).isNotNull();
        assertThat(s2Detail.getPrevDoc().getSlug()).isEqualTo("s-3");
        assertThat(s2Detail.getNextDoc()).isNull();

        when(docNodeMapper.selectOne(any())).thenReturn(parentDoc);
        when(docContentMapper.selectById(4L)).thenReturn(DocContent.builder()
                .docId(4L).publishedContent("P").publishedTocJson("[]").build());
        NoteDetailVO parentDetail = noteReaderService.getNoteBySlug("s-4", false);
        assertThat(parentDetail.getPrevDoc()).isNull();
        assertThat(parentDetail.getNextDoc()).isNotNull();
        assertThat(parentDetail.getNextDoc().getSlug()).isEqualTo("s-5");

        when(docNodeMapper.selectOne(any())).thenReturn(childDoc);
        when(docContentMapper.selectById(5L)).thenReturn(DocContent.builder()
                .docId(5L).publishedContent("C").publishedTocJson("[]").build());
        NoteDetailVO childDetail = noteReaderService.getNoteBySlug("s-5", false);
        assertThat(childDetail.getPrevDoc()).isNotNull();
        assertThat(childDetail.getPrevDoc().getSlug()).isEqualTo("s-4");
        assertThat(childDetail.getNextDoc()).isNull();
    }

    @Test
    void getNoteBySlugAndGetTaxonomiesReturnCategoriesAndTags() {
        DocNode d1 = node(1L, 0L, "DOC", "PUBLIC", true, 0);
        d1.setCategory(" 后端 ");
        d1.setTags("Java,Spring");
        DocNode d2 = node(2L, 0L, "DOC", "PRIVATE", false, 10);
        d2.setCategory("效率工具");
        d2.setTags("java,Obsidian");
        DocNode d3 = node(3L, 0L, "DOC", "PUBLIC", true, 20);
        d3.setCategory("  ");
        d3.setTags("");

        when(docNodeMapper.selectOne(any())).thenReturn(d1);
        when(docNodeMapper.selectList(any())).thenReturn(List.of(d1, d2, d3));
        when(docContentMapper.selectById(1L)).thenReturn(DocContent.builder()
                .docId(1L).publishedContent("Body").publishedTocJson("[]").build());

        NoteDetailVO detail = noteReaderService.getNoteBySlug("s-1", true);
        assertThat(detail.getCategory()).isEqualTo("后端");
        assertThat(detail.getTags()).containsExactly("Java", "Spring");

        NoteTaxonomiesVO taxonomies = noteReaderService.getTaxonomies();
        assertThat(taxonomies.getCategories()).containsExactly("后端", "效率工具");
        assertThat(taxonomies.getTags()).containsExactly("Java", "Obsidian", "Spring");
    }

    private DocNode node(Long id, Long parentId, String type, String visibility, boolean published, int sortOrder) {
        return node(id, parentId, type, visibility, published, sortOrder, parentId == 0L ? 1 : 2);
    }

    private DocNode node(Long id, Long parentId, String type, String visibility, boolean published, int sortOrder, int depth) {
        return DocNode.builder()
                .id(id)
                .parentId(parentId)
                .nodeType(type)
                .slug("s-" + id)
                .title("Title " + id)
                .visibility(visibility)
                .isPublished(published)
                .hasUnpublishedChanges(false)
                .currentVersionNo(published ? 1 : 0)
                .wordCount(published ? 100 : 0)
                .excerpt("excerpt " + id)
                .depth(depth)
                .sortOrder(sortOrder)
                .deletedTs(0L)
                .build();
    }
}
