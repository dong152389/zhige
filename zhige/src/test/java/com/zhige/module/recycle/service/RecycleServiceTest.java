package com.zhige.module.recycle.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.entity.DocVersion;
import com.zhige.module.doc.event.AfterCommitExecutor;
import com.zhige.module.doc.event.BookTreeChangedEvent;
import com.zhige.module.doc.event.DocPublishedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.mapper.DocVersionMapper;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.entity.KbInteraction;
import com.zhige.module.kb.mapper.KbBookMapper;
import com.zhige.module.kb.mapper.KbInteractionMapper;
import com.zhige.module.recycle.constant.RecycleConstants;
import com.zhige.module.recycle.dto.RecycleActionRequest;
import com.zhige.module.recycle.vo.RecycleBinVO;
import com.zhige.module.search.event.BookSearchSyncEvent;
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

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecycleServiceTest {

    @Mock
    private KbBookMapper kbBookMapper;
    @Mock
    private KbInteractionMapper kbInteractionMapper;
    @Mock
    private DocNodeMapper docNodeMapper;
    @Mock
    private DocContentMapper docContentMapper;
    @Mock
    private DocVersionMapper docVersionMapper;
    @Mock
    private AfterCommitExecutor afterCommitExecutor;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private RecycleService recycleService;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, KbBook.class);
        TableInfoHelper.initTableInfo(assistant, KbInteraction.class);
        TableInfoHelper.initTableInfo(assistant, DocNode.class);
        TableInfoHelper.initTableInfo(assistant, DocContent.class);
        TableInfoHelper.initTableInfo(assistant, DocVersion.class);
    }

    @BeforeEach
    void setUp() {
        lenient().doAnswer(inv -> {
            Runnable action = inv.getArgument(0);
            action.run();
            return null;
        }).when(afterCommitExecutor).execute(any(Runnable.class));
    }

    @Test
    void restoreDirectDeletedNodeRestoresOnlySameBatchCascadeChildren() {
        long batchTs = 1700000002000L;
        KbBook activeBook = KbBook.builder().id(10L).ownerId(1L).name("Docs").deletedTs(0L).build();
        DocNode directParent = DocNode.builder()
                .id(100L).bookId(10L).parentId(50L).nodeType(DocConstants.NODE_TYPE_GROUP)
                .slug("group-a").title("Group A").depth(2).isPublished(false)
                .deletedTs(batchTs).deleteSource(DocConstants.DELETE_SOURCE_DIRECT)
                .build();
        DocNode activeParent = DocNode.builder()
                .id(50L).bookId(10L).parentId(0L).nodeType(DocConstants.NODE_TYPE_GROUP)
                .slug("root-group").title("Root Group").depth(1).sortOrder(10).deletedTs(0L)
                .build();
        DocNode sameBatchCascadeChild = DocNode.builder()
                .id(101L).bookId(10L).parentId(100L).nodeType(DocConstants.NODE_TYPE_DOC)
                .slug("child-doc").title("Child Doc").depth(3).isPublished(true)
                .deletedTs(batchTs).deleteSource(DocConstants.DELETE_SOURCE_CASCADE)
                .build();
        DocNode sameBatchCascadeDraft = DocNode.builder()
                .id(102L).bookId(10L).parentId(101L).nodeType(DocConstants.NODE_TYPE_DOC)
                .slug("grandchild-draft").title("Grandchild Draft").depth(4).isPublished(false)
                .deletedTs(batchTs).deleteSource(DocConstants.DELETE_SOURCE_CASCADE)
                .build();
        // Historical DIRECT child (deleted earlier) or unrelated CASCADE row must NOT be returned or restored.
        DocNode historicalDirectChild = DocNode.builder()
                .id(103L).bookId(10L).parentId(100L).nodeType(DocConstants.NODE_TYPE_DOC)
                .slug("old-direct").title("Old Direct").depth(3).isPublished(true)
                .deletedTs(1700000001000L).deleteSource(DocConstants.DELETE_SOURCE_DIRECT)
                .build();
        DocNode unrelatedSameTsCascade = DocNode.builder()
                .id(999L).bookId(10L).parentId(888L).nodeType(DocConstants.NODE_TYPE_DOC)
                .slug("unrelated").title("Unrelated").depth(2).isPublished(true)
                .deletedTs(batchTs).deleteSource(DocConstants.DELETE_SOURCE_CASCADE)
                .build();

        when(docNodeMapper.selectById(100L)).thenReturn(directParent);
        when(kbBookMapper.selectById(10L)).thenReturn(activeBook);
        // First selectList: CASCADE query (simulate DB filtering by bookId, deletedTs=batchTs, deleteSource=CASCADE).
        // Second selectList: active nodes query.
        when(docNodeMapper.selectList(any())).thenAnswer(inv -> {
            LambdaQueryWrapper<DocNode> qw = inv.getArgument(0);
            String sql = qw.getSqlSegment();
            if (sql.contains("delete_source")) {
                // Verify query strictly restricts delete_source = 'CASCADE' and deleted_ts = batchTs
                assertThat(qw.getParamNameValuePairs().values())
                        .contains(DocConstants.DELETE_SOURCE_CASCADE, batchTs, 10L)
                        .doesNotContain(DocConstants.DELETE_SOURCE_DIRECT);
                return List.of(sameBatchCascadeChild, sameBatchCascadeDraft, unrelatedSameTsCascade);
            }
            return List.of(activeParent);
        });

        recycleService.restore(1L, new RecycleActionRequest("NODE", "100"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<DocNode>> updateCaptor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(docNodeMapper, times(3)).update(isNull(), updateCaptor.capture());

        List<LambdaUpdateWrapper<DocNode>> updates = updateCaptor.getAllValues();
        // Trigger lazy WHERE segment rendering so paramNameValuePairs includes eq(id, ...).
        List<Object> updatedIds = updates.stream()
                .flatMap(uw -> {
                    assertThat(uw.getSqlSegment()).contains("id =").contains("book_id =").contains("deleted_ts =");
                    return uw.getParamNameValuePairs().values().stream();
                })
                .toList();
        assertThat(updatedIds).contains(100L, 101L, 102L);
        assertThat(updatedIds).doesNotContain(historicalDirectChild.getId(), unrelatedSameTsCascade.getId());

        // Verify delete_source is explicitly cleared to null and deleted_ts to 0L.
        for (LambdaUpdateWrapper<DocNode> uw : updates) {
            assertThat(uw.getSqlSet()).contains("deleted_ts=").contains("delete_source=");
            assertThat(uw.getParamNameValuePairs().values()).contains(0L).containsNull();
        }

        // Only published DOC node (101L) triggers DocPublishedEvent; draft (102L) and GROUP (100L) do not.
        verify(eventPublisher).publishEvent(new BookTreeChangedEvent(10L));
        verify(eventPublisher).publishEvent(new DocPublishedEvent(10L, 101L));
        verify(eventPublisher, never()).publishEvent(new DocPublishedEvent(10L, 102L));
        verify(eventPublisher, never()).publishEvent(new DocPublishedEvent(10L, 100L));
    }

    @Test
    void restoreNodeWithDeletedOrTooDeepParentFallsBackToRootAndRecomputesDepths() {
        long batchTs = 1700000005000L;
        KbBook activeBook = KbBook.builder().id(10L).ownerId(1L).name("Docs").deletedTs(0L).build();
        DocNode rootDeleted = DocNode.builder()
                .id(200L).bookId(10L).parentId(99L).nodeType(DocConstants.NODE_TYPE_GROUP)
                .slug("section").title("Section").depth(3).isPublished(false)
                .deletedTs(batchTs).deleteSource(DocConstants.DELETE_SOURCE_DIRECT)
                .build();
        DocNode cascadeChild = DocNode.builder()
                .id(201L).bookId(10L).parentId(200L).nodeType(DocConstants.NODE_TYPE_DOC)
                .slug("intro").title("Intro").depth(4).isPublished(true)
                .deletedTs(batchTs).deleteSource(DocConstants.DELETE_SOURCE_CASCADE)
                .build();
        DocNode activeRootSibling = DocNode.builder()
                .id(11L).bookId(10L).parentId(0L).nodeType(DocConstants.NODE_TYPE_DOC)
                .slug("section").title("Existing Section").depth(1).sortOrder(20).deletedTs(0L)
                .build();

        when(docNodeMapper.selectById(200L)).thenReturn(rootDeleted);
        when(kbBookMapper.selectById(10L)).thenReturn(activeBook);
        when(docNodeMapper.selectList(any())).thenAnswer(inv -> {
            LambdaQueryWrapper<DocNode> qw = inv.getArgument(0);
            if (qw.getSqlSegment().contains("delete_source")) {
                return List.of(cascadeChild);
            }
            // Original parent 99L is missing from active nodes.
            return List.of(activeRootSibling);
        });

        recycleService.restore(1L, new RecycleActionRequest("NODE", "200"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<DocNode>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(docNodeMapper, times(2)).update(isNull(), captor.capture());

        LambdaUpdateWrapper<DocNode> rootUpdate = captor.getAllValues().get(0);
        assertThat(rootUpdate.getSqlSet()).contains("parent_id=").contains("sort_order=").contains("depth=").contains("slug=");
        Map<String, Object> rootParams = rootUpdate.getParamNameValuePairs();
        // Attached to root (parent_id=0, depth=1, sort_order=30) with collision-free renamed slug.
        assertThat(rootParams.values()).contains(0L, 1, 30);
        String renamedSlug = rootParams.values().stream()
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .filter(s -> s.startsWith("section-r"))
                .findFirst()
                .orElse(null);
        assertThat(renamedSlug).isNotNull().hasSizeLessThanOrEqualTo(64);

        LambdaUpdateWrapper<DocNode> childUpdate = captor.getAllValues().get(1);
        assertThat(childUpdate.getParamNameValuePairs().values()).contains(2, "intro");
    }

    @Test
    void restoreNodeWhenBookDeletedThrowsBadRequest() {
        DocNode node = DocNode.builder()
                .id(300L).bookId(20L).deletedTs(1700000005000L)
                .deleteSource(DocConstants.DELETE_SOURCE_DIRECT)
                .build();
        KbBook deletedBook = KbBook.builder().id(20L).ownerId(1L).deletedTs(1700000006000L).build();
        when(docNodeMapper.selectById(300L)).thenReturn(node);
        when(kbBookMapper.selectById(20L)).thenReturn(deletedBook);

        assertThatThrownBy(() -> recycleService.restore(1L, new RecycleActionRequest("NODE", "300")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(docNodeMapper, never()).update(any(), any());
    }

    @Test
    void restoreBookClearsDeletedTsHandlesSlugCollisionAndDoesNotTouchNodes() {
        String longSlug = "a".repeat(64);
        KbBook deletedBook = KbBook.builder()
                .id(55L).ownerId(1L).slug(longSlug).name("My Book").deletedTs(1700000005000L)
                .build();
        when(kbBookMapper.selectById(55L)).thenReturn(deletedBook);
        // First slug check collides; second (renamed) does not.
        when(kbBookMapper.selectCount(any())).thenReturn(1L, 0L);

        recycleService.restore(1L, new RecycleActionRequest("BOOK", "55"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<LambdaUpdateWrapper<KbBook>> captor = ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(kbBookMapper).update(isNull(), captor.capture());
        String newSlug = captor.getValue().getParamNameValuePairs().values().stream()
                .filter(String.class::isInstance)
                .map(String.class::cast)
                .findFirst()
                .orElse("");
        assertThat(newSlug).contains("-r").hasSizeLessThanOrEqualTo(64);
        assertThat(captor.getValue().getParamNameValuePairs().values()).contains(0L);

        // Must NEVER touch doc_node rows when restoring a book.
        verify(docNodeMapper, never()).update(any(), any());
        verify(eventPublisher).publishEvent(new BookTreeChangedEvent(55L));
        verify(eventPublisher).publishEvent(new BookSearchSyncEvent(55L, false));
    }

    @Test
    void getRecycleBinCountsOnlySameBatchCascadeDescendants() {
        long ts = 1700000010000L;
        KbBook activeBook = KbBook.builder().id(10L).ownerId(1L).name("Java Notes").deletedTs(0L).build();
        KbBook deletedBook = KbBook.builder().id(20L).ownerId(1L).slug("old-kb").name("Old KB").visibility("PRIVATE").deletedTs(ts).build();
        DocNode directNode = DocNode.builder()
                .id(100L).bookId(10L).nodeType("GROUP").title("Chapter 1").slug("ch1").deletedTs(ts).deleteSource("DIRECT").build();
        DocNode cascade1 = DocNode.builder().id(101L).bookId(10L).parentId(100L).deletedTs(ts).deleteSource("CASCADE").build();
        DocNode cascade2 = DocNode.builder().id(102L).bookId(10L).parentId(101L).deletedTs(ts).deleteSource("CASCADE").build();
        DocNode differentBatchCascade = DocNode.builder().id(103L).bookId(10L).parentId(100L).deletedTs(ts - 1000L).deleteSource("CASCADE").build();

        when(kbBookMapper.selectList(any())).thenReturn(List.of(deletedBook), List.of(activeBook));
        when(docNodeMapper.selectList(any())).thenReturn(
                List.of(directNode),
                List.of(cascade1, cascade2, differentBatchCascade)
        );

        RecycleBinVO bin = recycleService.getRecycleBin(1L);

        assertThat(bin.getBooks()).hasSize(1);
        assertThat(bin.getBooks().getFirst().getId()).isEqualTo("20");
        assertThat(bin.getNodes()).hasSize(1);
        assertThat(bin.getNodes().getFirst().getChildCount()).isEqualTo(2);
        assertThat(bin.getNodes().getFirst().getBookName()).isEqualTo("Java Notes");
    }

    @Test
    void purgeExpiredItemsDeletesOnlyRecordsOlderThanCutoff() {
        long now = 1766760000000L;
        long cutoff = now - RecycleConstants.RETENTION_MILLIS;

        KbBook expiredBook = KbBook.builder().id(77L).deletedTs(cutoff - 1000L).build();
        DocNode expiredNode = DocNode.builder().id(701L).bookId(10L).deletedTs(cutoff - 5000L).build();
        // Node belonging to expiredBook 77L should be skipped in node cleanup since already purged with its book.
        DocNode expiredNodeInExpiredBook = DocNode.builder().id(702L).bookId(77L).deletedTs(cutoff - 5000L).build();

        when(kbBookMapper.selectList(any())).thenAnswer(inv -> {
            LambdaQueryWrapper<KbBook> qw = inv.getArgument(0);
            assertThat(qw.getSqlSegment()).contains("deleted_ts >").contains("deleted_ts <");
            assertThat(qw.getParamNameValuePairs().values()).contains(0L, cutoff);
            return List.of(expiredBook);
        });
        when(docNodeMapper.selectList(any())).thenAnswer(inv -> {
            LambdaQueryWrapper<DocNode> qw = inv.getArgument(0);
            assertThat(qw.getSqlSegment()).contains("deleted_ts >").contains("deleted_ts <");
            assertThat(qw.getParamNameValuePairs().values()).contains(0L, cutoff);
            return List.of(expiredNode, expiredNodeInExpiredBook);
        });

        int purged = recycleService.purgeExpiredItems(cutoff);

        assertThat(purged).isEqualTo(2);
        verify(docVersionMapper, times(2)).delete(any());
        verify(docContentMapper, times(2)).delete(any());
        verify(docNodeMapper, times(2)).delete(any());
        verify(kbInteractionMapper).delete(any());
        verify(kbBookMapper).delete(any());
    }

    @Test
    void purgeNodeRejectsOtherUsersAndCascadeItems() {
        DocNode cascadeNode = DocNode.builder()
                .id(501L).bookId(10L).deletedTs(1700000000000L).deleteSource(DocConstants.DELETE_SOURCE_CASCADE).build();
        when(docNodeMapper.selectById(501L)).thenReturn(cascadeNode);

        assertThatThrownBy(() -> recycleService.purge(1L, "NODE", "501"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        DocNode directNode = DocNode.builder()
                .id(502L).bookId(10L).deletedTs(1700000000000L).deleteSource(DocConstants.DELETE_SOURCE_DIRECT).build();
        KbBook otherUsersBook = KbBook.builder().id(10L).ownerId(99L).deletedTs(0L).build();
        when(docNodeMapper.selectById(502L)).thenReturn(directNode);
        when(kbBookMapper.selectById(10L)).thenReturn(otherUsersBook);

        assertThatThrownBy(() -> recycleService.purge(1L, "NODE", "502"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }
}
