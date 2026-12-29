package com.zhige.module.doc.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.dto.PublishDocRequest;
import com.zhige.module.doc.dto.SaveDraftRequest;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.entity.DocVersion;
import com.zhige.module.doc.event.AfterCommitExecutor;
import com.zhige.module.doc.event.NotePublishedEvent;
import com.zhige.module.doc.event.TreeChangedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.mapper.DocVersionMapper;
import com.zhige.module.doc.vo.NoteDraftVO;
import com.zhige.module.doc.vo.NotePublishVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NoteEditServiceTest {

    @Mock
    private DocNodeMapper docNodeMapper;
    @Mock
    private DocContentMapper docContentMapper;
    @Mock
    private DocVersionMapper docVersionMapper;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private NoteEditService noteEditService;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, DocNode.class);
        TableInfoHelper.initTableInfo(assistant, DocContent.class);
        TableInfoHelper.initTableInfo(assistant, DocVersion.class);
    }

    @BeforeEach
    void setUp() {
        noteEditService = new NoteEditService(
                docNodeMapper,
                docContentMapper,
                docVersionMapper,
                new AfterCommitExecutor(),
                eventPublisher
        );
    }

    @Test
    void saveDraftUpdatesContentMarksUnpublishedAndEmitsEventOnVisibilityChange() {
        DocNode node = activeDoc(10L, "PUBLIC", true, 2);
        DocContent content = DocContent.builder().docId(10L).draftContent("old").publishedContent("pub").build();
        when(docNodeMapper.selectById(10L)).thenReturn(node);
        when(docContentMapper.selectById(10L)).thenReturn(content);

        NoteDraftVO vo = noteEditService.saveDraft(
                10L,
                new SaveDraftRequest("新标题", "new draft", "PRIVATE", "  技术随笔 ", List.of("Vue", "vue", "Vite,"))
        );

        assertThat(vo.getTitle()).isEqualTo("新标题");
        assertThat(vo.getVisibility()).isEqualTo("PRIVATE");
        assertThat(vo.getCategory()).isEqualTo("技术随笔");
        assertThat(vo.getTags()).containsExactly("Vue", "Vite");
        assertThat(vo.getDraftContent()).isEqualTo("new draft");
        assertThat(vo.isHasUnpublishedChanges()).isTrue();
        verify(eventPublisher).publishEvent(any(TreeChangedEvent.class));
        verify(eventPublisher).publishEvent(new NotePublishedEvent(10L));
    }

    @Test
    void saveDraftOnPublishedDocEvictsCacheWhenTaxonomyChangesAndSkipsWhenUnchanged() {
        DocNode node = activeDoc(11L, "PUBLIC", true, 1);
        node.setCategory("后端");
        node.setTags("Java");
        DocContent content = DocContent.builder().docId(11L).draftContent("body").publishedContent("body").build();
        when(docNodeMapper.selectById(11L)).thenReturn(node);
        when(docContentMapper.selectById(11L)).thenReturn(content);

        // No change to category/tags/visibility => no cache eviction events
        noteEditService.saveDraft(11L, new SaveDraftRequest("Doc 11", "body 2", null, "后端", List.of("Java")));
        verify(eventPublisher, never()).publishEvent(any());

        // Tag changed on published doc => evicts public cache
        NoteDraftVO updated = noteEditService.saveDraft(
                11L, new SaveDraftRequest("Doc 11", "body 3", null, "后端", List.of("Java", "Spring"))
        );
        assertThat(updated.getTags()).containsExactly("Java", "Spring");
        verify(eventPublisher).publishEvent(any(TreeChangedEvent.class));
        verify(eventPublisher).publishEvent(new NotePublishedEvent(11L));
    }

    @Test
    void saveDraftOnUnpublishedDocUpdatesTaxonomyWithoutEmittingCacheEvents() {
        DocNode draft = activeDoc(12L, "PUBLIC", false, 0);
        DocContent content = DocContent.builder().docId(12L).draftContent("old").build();
        when(docNodeMapper.selectById(12L)).thenReturn(draft);
        when(docContentMapper.selectById(12L)).thenReturn(content);

        NoteDraftVO vo = noteEditService.saveDraft(
                12L, new SaveDraftRequest("Draft", "new", null, "草稿分类", List.of("TagA"))
        );
        assertThat(vo.getCategory()).isEqualTo("草稿分类");
        assertThat(vo.getTags()).containsExactly("TagA");
        verify(eventPublisher, never()).publishEvent(any());
    }

    @Test
    void publishExtractsTocExcerptTrimsBeyond50VersionsAndEmitsPostCommitEvents() {
        DocNode node = activeDoc(20L, "PUBLIC", true, 50);
        String markdown = "# 标题\n\n## 第一节\n这是一段用于生成首页摘要的正文内容。".repeat(8);
        DocContent content = DocContent.builder().docId(20L).draftContent(markdown).build();
        when(docNodeMapper.selectById(20L)).thenReturn(node);
        when(docContentMapper.selectById(20L)).thenReturn(content);

        List<DocVersion> existing52 = new ArrayList<>();
        for (int v = 52; v >= 1; v--) {
            existing52.add(DocVersion.builder().id(1000L + v).docId(20L).versionNo(v).build());
        }
        when(docVersionMapper.selectList(any())).thenReturn(existing52);

        NotePublishVO vo = noteEditService.publish(
                1L,
                20L,
                new PublishDocRequest("v51 release", "PRIVATE", "  架构  ", List.of("Spring Boot", "spring boot", "MySQL"))
        );

        assertThat(vo.getId()).isEqualTo("20");
        assertThat(vo.getSlug()).isEqualTo("doc-20");
        assertThat(vo.getVersionNo()).isEqualTo(51);
        assertThat(vo.getWordCount()).isPositive();
        assertThat(vo.getExcerpt()).isNotBlank().hasSizeLessThanOrEqualTo(DocConstants.MAX_EXCERPT_LENGTH);
        assertThat(vo.getPublishedToc()).isNotEmpty();
        assertThat(node.getCategory()).isEqualTo("架构");
        assertThat(node.getTags()).isEqualTo("Spring Boot,MySQL");

        ArgumentCaptor<DocVersion> versionCaptor = ArgumentCaptor.forClass(DocVersion.class);
        verify(docVersionMapper).insert(versionCaptor.capture());
        assertThat(versionCaptor.getValue().getVersionNo()).isEqualTo(51);
        assertThat(versionCaptor.getValue().getCreatorId()).isEqualTo(1L);

        // Trims excess 2 oldest versions beyond 50
        verify(docVersionMapper).delete(any());
        verify(eventPublisher).publishEvent(new NotePublishedEvent(20L));
        verify(eventPublisher).publishEvent(any(TreeChangedEvent.class));
    }

    @Test
    void publishDoesNotDeleteWhenVersionCountAtMost50() {
        DocNode node = activeDoc(21L, "PUBLIC", false, 0);
        DocContent content = DocContent.builder().docId(21L).draftContent("## Hello\nWorld").build();
        when(docNodeMapper.selectById(21L)).thenReturn(node);
        when(docContentMapper.selectById(21L)).thenReturn(content);

        List<DocVersion> existing50 = new ArrayList<>();
        for (int v = 50; v >= 1; v--) {
            existing50.add(DocVersion.builder().id((long) v).docId(21L).versionNo(v).build());
        }
        when(docVersionMapper.selectList(any())).thenReturn(existing50);

        noteEditService.publish(1L, 21L, null);

        verify(docVersionMapper, never()).delete(any());
    }

    @Test
    void restoreVersionOverwritesDraftOnlyAndNeverPublishes() {
        DocNode node = activeDoc(30L, "PUBLIC", true, 3);
        DocContent content = DocContent.builder()
                .docId(30L).draftContent("current draft").publishedContent("live published").build();
        DocVersion v1 = DocVersion.builder().id(301L).docId(30L).versionNo(1).content("historical v1").build();
        when(docNodeMapper.selectById(30L)).thenReturn(node);
        when(docVersionMapper.selectOne(any())).thenReturn(v1);
        when(docContentMapper.selectById(30L)).thenReturn(content);

        NoteDraftVO vo = noteEditService.restoreVersion(30L, 301L);

        assertThat(vo.getDraftContent()).isEqualTo("historical v1");
        assertThat(vo.getPublishedContent()).isEqualTo("live published");
        assertThat(vo.isHasUnpublishedChanges()).isTrue();
        verify(docContentMapper).update(isNull(), any());
        verify(eventPublisher, never()).publishEvent(any());
    }

    /**
     * 验证放弃未发布草稿可将草稿正文与标题还原为当前已发布版本并清除未发布标记。
     */
    @Test
    void discardDraftRestoresPublishedContentAndTitleAndClearsUnpublishedFlag() {
        DocNode node = activeDoc(31L, "PUBLIC", true, 2);
        node.setTitle("临时修改后的标题");
        node.setHasUnpublishedChanges(true);
        DocContent content = DocContent.builder()
                .docId(31L)
                .draftContent("unpublished draft body")
                .publishedContent("live published body")
                .build();
        DocVersion latest = DocVersion.builder()
                .id(312L)
                .docId(31L)
                .versionNo(2)
                .title("线上正式标题")
                .build();
        when(docNodeMapper.selectById(31L)).thenReturn(node);
        when(docContentMapper.selectById(31L)).thenReturn(content);
        when(docVersionMapper.selectOne(any())).thenReturn(latest);

        NoteDraftVO vo = noteEditService.discardDraft(31L);

        assertThat(vo.getDraftContent()).isEqualTo("live published body");
        assertThat(vo.getTitle()).isEqualTo("线上正式标题");
        assertThat(vo.isHasUnpublishedChanges()).isFalse();
        verify(docContentMapper).update(isNull(), any());
        verify(docNodeMapper).update(isNull(), any());
        verify(eventPublisher).publishEvent(any(TreeChangedEvent.class));
        verify(eventPublisher).publishEvent(new NotePublishedEvent(31L));
    }

    /**
     * 验证从未发布过的草稿文档无法执行还原为已发布版操作。
     */
    @Test
    void discardDraftRejectsNeverPublishedDocWith40033() {
        DocNode draftOnly = activeDoc(32L, "PUBLIC", false, 0);
        when(docNodeMapper.selectById(32L)).thenReturn(draftOnly);

        assertThatThrownBy(() -> noteEditService.discardDraft(32L))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.DOC_NOT_PUBLISHED);
    }

    @Test
    void rejectsEditingNonDocNode() {
        DocNode group = DocNode.builder()
                .id(40L).nodeType(DocConstants.NODE_TYPE_GROUP).deletedTs(0L).build();
        when(docNodeMapper.selectById(40L)).thenReturn(group);

        assertThatThrownBy(() -> noteEditService.getDraft(40L))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.DOC_EDIT_ONLY_DOC_NODE);
    }

    private DocNode activeDoc(Long id, String visibility, boolean published, int versionNo) {
        return DocNode.builder()
                .id(id)
                .parentId(0L)
                .nodeType(DocConstants.NODE_TYPE_DOC)
                .slug("doc-" + id)
                .title("Doc " + id)
                .visibility(visibility)
                .isPublished(published)
                .hasUnpublishedChanges(false)
                .currentVersionNo(versionNo)
                .wordCount(10)
                .deletedTs(0L)
                .build();
    }
}
