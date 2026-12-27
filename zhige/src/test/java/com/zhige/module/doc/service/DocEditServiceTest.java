package com.zhige.module.doc.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.dto.PublishDocRequest;
import com.zhige.module.doc.dto.SaveDraftRequest;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.entity.DocVersion;
import com.zhige.module.doc.event.AfterCommitExecutor;
import com.zhige.module.doc.event.DocPublishedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.mapper.DocVersionMapper;
import com.zhige.module.doc.vo.DocDraftVO;
import com.zhige.module.doc.vo.DocPublishVO;
import com.zhige.module.doc.vo.DocVersionDetailVO;
import com.zhige.module.doc.vo.DocVersionSummaryVO;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.service.KbAccessService;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocEditServiceTest {

    @Mock
    private DocNodeMapper docNodeMapper;

    @Mock
    private DocContentMapper docContentMapper;

    @Mock
    private DocVersionMapper docVersionMapper;

    @Mock
    private SysUserMapper sysUserMapper;

    @Mock
    private KbAccessService kbAccessService;

    @Mock
    private AfterCommitExecutor afterCommitExecutor;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private DocEditService docEditService;

    private KbBook book;
    private DocNode docNode;
    private DocContent docContent;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, DocNode.class);
        TableInfoHelper.initTableInfo(assistant, DocContent.class);
        TableInfoHelper.initTableInfo(assistant, DocVersion.class);
    }

    @BeforeEach
    void setUp() {
        book = KbBook.builder().id(100L).ownerId(1L).name("Java Notes").slug("java-notes").deletedTs(0L).build();
        docNode = DocNode.builder()
                .id(200L)
                .bookId(100L)
                .parentId(0L)
                .nodeType(DocConstants.NODE_TYPE_DOC)
                .slug("intro")
                .title("Original Title")
                .isPublished(false)
                .hasUnpublishedChanges(true)
                .currentVersionNo(0)
                .wordCount(0)
                .deletedTs(0L)
                .build();
        docContent = DocContent.builder()
                .docId(200L)
                .bookId(100L)
                .draftContent("# Intro\n\n## Overview\n\nHello 知阁")
                .publishedContent("old published")
                .publishedTocJson("[]")
                .build();

        lenient().when(kbAccessService.requireActiveBook(100L)).thenReturn(book);
        lenient().when(docNodeMapper.selectById(200L)).thenReturn(docNode);
        lenient().when(docContentMapper.selectById(200L)).thenReturn(docContent);
        lenient().when(sysUserMapper.selectById(1L)).thenReturn(SysUser.builder().id(1L).username("alice").build());
        lenient().doAnswer(inv -> {
            Runnable action = inv.getArgument(0);
            action.run();
            return null;
        }).when(afterCommitExecutor).execute(any(Runnable.class));
    }

    @Test
    void getDraftCreatesContentDefensivelyAndSerializesIsPublished() {
        when(docContentMapper.selectById(200L)).thenReturn(null);

        DocDraftVO vo = docEditService.getDraft(1L, 200L);

        verify(docContentMapper).insert(any(DocContent.class));
        assertThat(vo.getId()).isEqualTo("200");
        assertThat(vo.getBookId()).isEqualTo("100");
        assertThat(vo.getOwnerUsername()).isEqualTo("alice");
        assertThat(vo.getDraftContent()).isEmpty();
        String json = JsonMapper.builder().build().writeValueAsString(vo);
        assertThat(json).contains("\"isPublished\":false");
    }

    @Test
    void saveDraftUpdatesTitleAndDraftOnly() {
        DocDraftVO vo = docEditService.saveDraft(1L, 200L, new SaveDraftRequest("  New Title  ", "updated md"));

        assertThat(vo.getTitle()).isEqualTo("New Title");
        assertThat(vo.getDraftContent()).isEqualTo("updated md");
        assertThat(vo.getPublishedContent()).isEqualTo("old published");
        assertThat(vo.isHasUnpublishedChanges()).isTrue();

        ArgumentCaptor<LambdaUpdateWrapper<DocContent>> contentWrapperCaptor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(docContentMapper).update(isNull(), contentWrapperCaptor.capture());
        assertThat(contentWrapperCaptor.getValue().getSqlSet()).contains("draft_content");
        assertThat(contentWrapperCaptor.getValue().getSqlSet()).doesNotContain("published_content");
    }

    @Test
    void publishSyncsPublishedContentExtractsTocInsertsVersionAndFiresEvent() {
        when(docVersionMapper.selectList(any())).thenReturn(List.of(
                DocVersion.builder().id(1L).versionNo(1).build()
        ));

        DocPublishVO vo = docEditService.publish(1L, 200L, new PublishDocRequest("First release"));

        assertThat(vo.getId()).isEqualTo("200");
        assertThat(vo.getVersionNo()).isEqualTo(1);
        assertThat(vo.getWordCount()).isEqualTo(5); // Intro + Overview + Hello + 知 + 阁
        assertThat(vo.getPublishedToc()).hasSize(1);
        assertThat(vo.getPublishedToc().getFirst().getId()).isEqualTo("overview");

        ArgumentCaptor<DocVersion> versionCaptor = ArgumentCaptor.forClass(DocVersion.class);
        verify(docVersionMapper).insert(versionCaptor.capture());
        assertThat(versionCaptor.getValue().getVersionNo()).isEqualTo(1);
        assertThat(versionCaptor.getValue().getChangeLog()).isEqualTo("First release");
        assertThat(versionCaptor.getValue().getCreatorId()).isEqualTo(1L);

        verify(docVersionMapper, never()).delete(any());
        verify(eventPublisher).publishEvent(new DocPublishedEvent(100L, 200L));
    }

    @Test
    void publishTrimsVersionsBeyondFiftyCap() {
        docNode.setCurrentVersionNo(52);
        List<DocVersion> existing53 = new ArrayList<>();
        for (int v = 53; v >= 1; v--) {
            existing53.add(DocVersion.builder().id(1000L + v).docId(200L).versionNo(v).build());
        }
        when(docVersionMapper.selectList(any())).thenReturn(existing53);

        DocPublishVO vo = docEditService.publish(1L, 200L, null);

        assertThat(vo.getVersionNo()).isEqualTo(53);
        ArgumentCaptor<LambdaQueryWrapper<DocVersion>> deleteCaptor =
                ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(docVersionMapper).delete(deleteCaptor.capture());
        LambdaQueryWrapper<DocVersion> wrapper = deleteCaptor.getValue();
        String sqlSegment = wrapper.getSqlSegment();
        assertThat(sqlSegment).contains("doc_id").contains("id IN");
        assertThat(wrapper.getParamNameValuePairs().values())
                .contains(200L, 1001L, 1002L, 1003L)
                .doesNotContain(1004L, 1053L);
    }

    @Test
    void restoreVersionWritesDraftOnlyWithoutModifyingPublishedContent() {
        docNode.setIsPublished(true);
        docNode.setHasUnpublishedChanges(false);
        docNode.setCurrentVersionNo(3);
        DocVersion v1 = DocVersion.builder()
                .id(901L)
                .docId(200L)
                .bookId(100L)
                .versionNo(1)
                .title("V1 Title")
                .content("restored v1 markdown")
                .build();
        when(docVersionMapper.selectOne(any())).thenReturn(v1);

        DocDraftVO vo = docEditService.restoreVersion(1L, 200L, 901L);

        assertThat(vo.getDraftContent()).isEqualTo("restored v1 markdown");
        assertThat(vo.getPublishedContent()).isEqualTo("old published");
        assertThat(vo.isPublished()).isTrue();
        assertThat(vo.isHasUnpublishedChanges()).isTrue();
        assertThat(vo.getCurrentVersionNo()).isEqualTo(3);

        ArgumentCaptor<LambdaUpdateWrapper<DocContent>> contentCaptor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(docContentMapper).update(isNull(), contentCaptor.capture());
        assertThat(contentCaptor.getValue().getSqlSet()).contains("draft_content");
        assertThat(contentCaptor.getValue().getSqlSet()).doesNotContain("published_content");

        ArgumentCaptor<LambdaUpdateWrapper<DocNode>> nodeCaptor =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(docNodeMapper).update(isNull(), nodeCaptor.capture());
        assertThat(nodeCaptor.getValue().getSqlSet()).contains("has_unpublished_changes");
        assertThat(nodeCaptor.getValue().getSqlSet()).doesNotContain("is_published");
        assertThat(nodeCaptor.getValue().getSqlSet()).doesNotContain("current_version_no");
    }

    @Test
    void listVersionsAndMissingVersionDetail() {
        when(docVersionMapper.selectList(any())).thenReturn(List.of(
                DocVersion.builder().id(11L).docId(200L).versionNo(2).title("V2").creatorId(1L).build()
        ));
        List<DocVersionSummaryVO> list = docEditService.listVersions(1L, 200L);
        assertThat(list).hasSize(1);
        assertThat(list.getFirst().getId()).isEqualTo("11");

        when(docVersionMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> docEditService.getVersionDetail(1L, 200L, 999L))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);

        DocVersion detail = DocVersion.builder()
                .id(11L).docId(200L).versionNo(2).title("V2").content("body").creatorId(1L).build();
        when(docVersionMapper.selectOne(any())).thenReturn(detail);
        DocVersionDetailVO detailVO = docEditService.getVersionDetail(1L, 200L, 11L);
        assertThat(detailVO.getContent()).isEqualTo("body");
    }

    @Test
    void rejectGroupNodeAsDoc() {
        docNode.setNodeType(DocConstants.NODE_TYPE_GROUP);
        assertThatThrownBy(() -> docEditService.getDraft(1L, 200L))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void afterCommitExecutorDefersWhenTransactionActive() {
        AfterCommitExecutor executor = new AfterCommitExecutor();
        AtomicBoolean ran = new AtomicBoolean(false);

        executor.execute(() -> ran.set(true));
        assertThat(ran).isTrue();

        ran.set(false);
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            executor.execute(() -> ran.set(true));
            assertThat(ran).isFalse();
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            assertThat(ran).isTrue();
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
