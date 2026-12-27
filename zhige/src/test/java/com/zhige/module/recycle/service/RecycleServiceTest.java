package com.zhige.module.recycle.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.entity.DocVersion;
import com.zhige.module.doc.event.AfterCommitExecutor;
import com.zhige.module.doc.event.NotePublishedEvent;
import com.zhige.module.doc.event.TreeChangedEvent;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.mapper.DocVersionMapper;
import com.zhige.module.recycle.constant.RecycleConstants;
import com.zhige.module.recycle.dto.RecycleActionRequest;
import com.zhige.module.recycle.vo.RecycleNodeVO;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecycleServiceTest {

    @Mock
    private DocNodeMapper docNodeMapper;
    @Mock
    private DocContentMapper docContentMapper;
    @Mock
    private DocVersionMapper docVersionMapper;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    private RecycleService recycleService;

    @BeforeAll
    static void initTableInfo() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, DocNode.class);
        TableInfoHelper.initTableInfo(assistant, DocContent.class);
        TableInfoHelper.initTableInfo(assistant, DocVersion.class);
    }

    @BeforeEach
    void setUp() {
        recycleService = new RecycleService(
                docNodeMapper,
                docContentMapper,
                docVersionMapper,
                new AfterCommitExecutor(),
                eventPublisher
        );
    }

    @Test
    void getRecycleNodesShowsOnlyDirectItemsWithSameBatchCascadeCount() {
        long batchTs = 1700000000000L;
        DocNode directFolder = DocNode.builder()
                .id(1L).parentId(0L).nodeType("GROUP").title("旧目录").slug("old-dir")
                .visibility("PUBLIC").deletedTs(batchTs).deleteSource(DocConstants.DELETE_SOURCE_DIRECT).build();
        DocNode cascadeChild = DocNode.builder()
                .id(2L).parentId(1L).deletedTs(batchTs).deleteSource(DocConstants.DELETE_SOURCE_CASCADE).build();
        DocNode cascadeGrand = DocNode.builder()
                .id(3L).parentId(2L).deletedTs(batchTs).deleteSource(DocConstants.DELETE_SOURCE_CASCADE).build();
        DocNode otherBatchCascade = DocNode.builder()
                .id(4L).parentId(1L).deletedTs(batchTs - 5000).deleteSource(DocConstants.DELETE_SOURCE_CASCADE).build();

        when(docNodeMapper.selectList(any()))
                .thenReturn(List.of(directFolder))
                .thenReturn(List.of(cascadeChild, cascadeGrand, otherBatchCascade));

        List<RecycleNodeVO> list = recycleService.getRecycleNodes();

        assertThat(list).hasSize(1);
        assertThat(list.getFirst().getId()).isEqualTo("1");
        assertThat(list.getFirst().getChildCount()).isEqualTo(2);
    }

    @Test
    void restoreNodeRestoresOnlySameBatchCascadeAndExcludesDirectChild() {
        long batchTs = 1700000001000L;
        DocNode directGroup = DocNode.builder()
                .id(10L).parentId(99L).nodeType("GROUP").slug("grp").title("Group")
                .depth(2).deletedTs(batchTs).deleteSource(DocConstants.DELETE_SOURCE_DIRECT).build();
        DocNode cascadePublishedDoc = DocNode.builder()
                .id(11L).parentId(10L).nodeType("DOC").slug("pub-doc").title("Pub")
                .depth(3).isPublished(true).deletedTs(batchTs).deleteSource(DocConstants.DELETE_SOURCE_CASCADE).build();
        // Historical DIRECT child is NOT returned by same-batch CASCADE query
        DocNode activeCollision = DocNode.builder()
                .id(50L).parentId(0L).nodeType("DOC").slug("pub-doc").title("Existing")
                .depth(1).sortOrder(0).deletedTs(0L).build();

        when(docNodeMapper.selectById(10L)).thenReturn(directGroup);
        when(docNodeMapper.selectList(any()))
                .thenReturn(List.of(cascadePublishedDoc))
                .thenReturn(List.of(activeCollision));

        recycleService.restoreNode(new RecycleActionRequest("10"));

        // Exactly 2 updates: root group (id=10) + same-batch cascade child (id=11)
        verify(docNodeMapper, times(2)).update(isNull(), any());
        verify(eventPublisher).publishEvent(any(TreeChangedEvent.class));
        verify(eventPublisher).publishEvent(new NotePublishedEvent(11L));
        verify(eventPublisher, never()).publishEvent(new NotePublishedEvent(10L));
    }

    @Test
    void purgeExpiredItemsDeletesVersionsContentsAndNodesOlderThan30Days() {
        long cutoff = System.currentTimeMillis() - RecycleConstants.RETENTION_MILLIS;
        when(docNodeMapper.selectList(any())).thenReturn(
                List.of(DocNode.builder().id(101L).build(), DocNode.builder().id(102L).build())
        );

        int purged = recycleService.purgeExpiredItems(cutoff);

        assertThat(purged).isEqualTo(2);
        verify(docVersionMapper).delete(any());
        verify(docContentMapper).delete(any());
        verify(docNodeMapper).delete(any());
    }

    @Test
    void purgeExpiredItemsReturnsZeroWhenNothingExpired() {
        when(docNodeMapper.selectList(any())).thenReturn(List.of());

        int purged = recycleService.purgeExpiredItems(System.currentTimeMillis());

        assertThat(purged).isZero();
        verify(docVersionMapper, never()).delete(any());
        verify(docContentMapper, never()).delete(any());
        verify(docNodeMapper, never()).delete(any());
    }
}
