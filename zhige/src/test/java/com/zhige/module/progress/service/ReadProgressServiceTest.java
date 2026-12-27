package com.zhige.module.progress.service;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.progress.dto.UpsertReadProgressRequest;
import com.zhige.module.progress.entity.UserReadProgress;
import com.zhige.module.progress.mapper.UserReadProgressMapper;
import com.zhige.module.progress.vo.ReadProgressItemVO;
import com.zhige.module.progress.vo.ReadProgressSummaryVO;
import com.zhige.module.progress.vo.SectionProgressVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReadProgressServiceTest {

    @Mock
    private UserReadProgressMapper userReadProgressMapper;
    @Mock
    private DocNodeMapper docNodeMapper;

    private ReadProgressService readProgressService;

    @BeforeEach
    void setUp() {
        readProgressService = new ReadProgressService(userReadProgressMapper, docNodeMapper);
    }

    @Test
    void upsertProgressInsertsNewRowWithSectionTitle() {
        DocNode section = DocNode.builder()
                .id(1L).parentId(0L).nodeType("GROUP").title("Java 专栏").sortOrder(0).deletedTs(0L).build();
        DocNode subGroup = DocNode.builder()
                .id(2L).parentId(1L).nodeType("GROUP").title("Spring").sortOrder(0).deletedTs(0L).build();
        DocNode doc = DocNode.builder()
                .id(10L).parentId(2L).nodeType("DOC").slug("spring-ioc").title("Spring IoC")
                .isPublished(true).sortOrder(0).deletedTs(0L).build();

        when(docNodeMapper.selectOne(any())).thenReturn(doc);
        when(userReadProgressMapper.selectOne(any())).thenReturn(null);
        when(docNodeMapper.selectList(any())).thenReturn(List.of(section, subGroup, doc));

        ReadProgressItemVO result = readProgressService.upsertProgress(
                100L, 10L, new UpsertReadProgressRequest(45, "  bean-lifecycle  "));

        ArgumentCaptor<UserReadProgress> captor = ArgumentCaptor.forClass(UserReadProgress.class);
        verify(userReadProgressMapper).insert(captor.capture());
        UserReadProgress inserted = captor.getValue();
        assertThat(inserted.getUserId()).isEqualTo(100L);
        assertThat(inserted.getDocId()).isEqualTo(10L);
        assertThat(inserted.getProgressPercent()).isEqualTo(45);
        assertThat(inserted.getLastHeadingId()).isEqualTo("bean-lifecycle");
        assertThat(inserted.getReadCount()).isEqualTo(1);
        assertThat(inserted.getLastReadAt()).isNotNull();

        assertThat(result.getDocId()).isEqualTo("10");
        assertThat(result.getSlug()).isEqualTo("spring-ioc");
        assertThat(result.getTitle()).isEqualTo("Spring IoC");
        assertThat(result.getSectionTitle()).isEqualTo("Java 专栏");
        assertThat(result.getProgressPercent()).isEqualTo(45);
        assertThat(result.getLastHeadingId()).isEqualTo("bean-lifecycle");
        assertThat(result.getReadCount()).isEqualTo(1);
    }

    @Test
    void upsertProgressUsesMaxPercentAndRespectsFiveMinuteCooldown() {
        DocNode rootDoc = DocNode.builder()
                .id(11L).parentId(0L).nodeType("DOC").slug("standalone").title("独立笔记")
                .isPublished(true).deletedTs(0L).build();
        when(docNodeMapper.selectOne(any())).thenReturn(rootDoc);

        UserReadProgress recentExisting = UserReadProgress.builder()
                .id(50L).userId(100L).docId(11L)
                .progressPercent(75).lastHeadingId("sec-core").readCount(2)
                .lastReadAt(LocalDateTime.now().minusMinutes(2))
                .build();
        when(userReadProgressMapper.selectOne(any())).thenReturn(recentExisting);

        // Within 5-min cooldown: lower percent does not regress, blank heading preserved, readCount stays 2
        ReadProgressItemVO withinCooldown = readProgressService.upsertProgress(
                100L, 11L, new UpsertReadProgressRequest(30, "   "));
        assertThat(withinCooldown.getProgressPercent()).isEqualTo(75);
        assertThat(withinCooldown.getLastHeadingId()).isEqualTo("sec-core");
        assertThat(withinCooldown.getReadCount()).isEqualTo(2);
        assertThat(withinCooldown.getSectionTitle()).isEmpty();
        verify(userReadProgressMapper).updateById(recentExisting);

        // Older than 5 minutes: readCount increments, higher percent & new heading applied
        recentExisting.setLastReadAt(LocalDateTime.now().minusMinutes(6));
        ReadProgressItemVO afterCooldown = readProgressService.upsertProgress(
                100L, 11L, new UpsertReadProgressRequest(95, "sec-summary"));
        assertThat(afterCooldown.getProgressPercent()).isEqualTo(95);
        assertThat(afterCooldown.getLastHeadingId()).isEqualTo("sec-summary");
        assertThat(afterCooldown.getReadCount()).isEqualTo(3);
    }

    @Test
    void upsertProgressRejectsMissingOrGroupNodeWith40406() {
        when(docNodeMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> readProgressService.upsertProgress(100L, 999L, new UpsertReadProgressRequest(50, "")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.DOC_NOT_FOUND);

        DocNode groupNode = DocNode.builder()
                .id(2L).parentId(0L).nodeType("GROUP").title("分组").deletedTs(0L).build();
        when(docNodeMapper.selectOne(any())).thenReturn(groupNode);
        assertThatThrownBy(() -> readProgressService.upsertProgress(100L, 2L, new UpsertReadProgressRequest(50, "")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.DOC_NOT_FOUND);

        verify(userReadProgressMapper, never()).insert(any(UserReadProgress.class));
        verify(userReadProgressMapper, never()).updateById(any(UserReadProgress.class));
    }

    @Test
    void getSummaryComputesStatsIgnoresDeletedDocsAndCapsRecentAndSections() {
        LocalDateTime base = LocalDateTime.of(2026, 12, 20, 12, 0);

        DocNode sec1 = DocNode.builder().id(1L).parentId(0L).nodeType("GROUP").title("Java").sortOrder(10).deletedTs(0L).build();
        DocNode d1a = DocNode.builder().id(101L).parentId(1L).nodeType("DOC").slug("j1").title("J1").isPublished(true).sortOrder(10).deletedTs(0L).build();
        DocNode d1b = DocNode.builder().id(102L).parentId(1L).nodeType("DOC").slug("j2").title("J2").isPublished(true).sortOrder(20).deletedTs(0L).build();
        DocNode d1Draft = DocNode.builder().id(103L).parentId(1L).nodeType("DOC").slug("j-draft").title("J Draft").isPublished(false).sortOrder(30).deletedTs(0L).build();

        DocNode sec2 = DocNode.builder().id(2L).parentId(0L).nodeType("GROUP").title("Go").sortOrder(20).deletedTs(0L).build();
        DocNode d2a = DocNode.builder().id(201L).parentId(2L).nodeType("DOC").slug("g1").title("G1").isPublished(true).sortOrder(10).deletedTs(0L).build();

        DocNode sec3 = DocNode.builder().id(3L).parentId(0L).nodeType("GROUP").title("Rust").sortOrder(30).deletedTs(0L).build();
        DocNode d3a = DocNode.builder().id(301L).parentId(3L).nodeType("DOC").slug("r1").title("R1").isPublished(true).sortOrder(10).deletedTs(0L).build();

        DocNode sec4 = DocNode.builder().id(4L).parentId(0L).nodeType("GROUP").title("K8s").sortOrder(40).deletedTs(0L).build();
        DocNode d4a = DocNode.builder().id(401L).parentId(4L).nodeType("DOC").slug("k1").title("K1").isPublished(true).sortOrder(10).deletedTs(0L).build();

        DocNode sec5Unread = DocNode.builder().id(5L).parentId(0L).nodeType("GROUP").title("Unread").sortOrder(50).deletedTs(0L).build();
        DocNode d5a = DocNode.builder().id(501L).parentId(5L).nodeType("DOC").slug("u1").title("U1").isPublished(true).sortOrder(10).deletedTs(0L).build();

        when(docNodeMapper.selectList(any())).thenReturn(List.of(
                sec1, d1a, d1b, d1Draft,
                sec2, d2a,
                sec3, d3a,
                sec4, d4a,
                sec5Unread, d5a
        ));

        // 6 published docs total: j1, j2, g1, r1, k1, u1
        // Progress rows include 1 deleted doc (id 999) which must be ignored!
        List<UserReadProgress> progressRows = List.of(
                UserReadProgress.builder().id(1L).userId(1L).docId(999L).progressPercent(100).readCount(1).lastReadAt(base.plusHours(10)).build(),
                UserReadProgress.builder().id(2L).userId(1L).docId(401L).progressPercent(95).lastHeadingId("h-k").readCount(2).lastReadAt(base.plusHours(5)).build(),
                UserReadProgress.builder().id(3L).userId(1L).docId(301L).progressPercent(89).lastHeadingId("h-r").readCount(1).lastReadAt(base.plusHours(4)).build(),
                UserReadProgress.builder().id(4L).userId(1L).docId(101L).progressPercent(90).lastHeadingId("h-j1").readCount(3).lastReadAt(base.plusHours(3)).build(),
                UserReadProgress.builder().id(5L).userId(1L).docId(201L).progressPercent(50).lastHeadingId("h-g").readCount(1).lastReadAt(base.plusHours(2)).build(),
                UserReadProgress.builder().id(6L).userId(1L).docId(102L).progressPercent(20).lastHeadingId("h-j2").readCount(1).lastReadAt(base.plusHours(1)).build()
        );
        when(userReadProgressMapper.selectList(any())).thenReturn(progressRows);

        ReadProgressSummaryVO summary = readProgressService.getSummary(1L);

        assertThat(summary.getTotalDocCount()).isEqualTo(6);
        assertThat(summary.getReadDocCount()).isEqualTo(5);
        // Completed threshold >= 90: k1 (95), j1 (90) => 2 (r1=89 excluded!)
        assertThat(summary.getCompletedDocCount()).isEqualTo(2);
        // round(5 * 100 / 6) = 83
        assertThat(summary.getOverallPercent()).isEqualTo(83);

        // recentReads capped at 4, deleted doc 999 ignored
        assertThat(summary.getRecentReads())
                .extracting(ReadProgressItemVO::getDocId, ReadProgressItemVO::getSectionTitle, ReadProgressItemVO::getProgressPercent)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("401", "K8s", 95),
                        org.assertj.core.groups.Tuple.tuple("301", "Rust", 89),
                        org.assertj.core.groups.Tuple.tuple("101", "Java", 90),
                        org.assertj.core.groups.Tuple.tuple("201", "Go", 50)
                );

        // sectionProgress capped at 3, sorted by latest read timestamp DESC: K8s (+5h), Rust (+4h), Java (+3h, 2/2=100%)
        assertThat(summary.getSectionProgress())
                .extracting(
                        SectionProgressVO::getSectionId,
                        SectionProgressVO::getSectionTitle,
                        SectionProgressVO::getFirstDocSlug,
                        SectionProgressVO::getReadCount,
                        SectionProgressVO::getTotalCount,
                        SectionProgressVO::getPercent
                )
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("4", "K8s", "k1", 1, 1, 100),
                        org.assertj.core.groups.Tuple.tuple("3", "Rust", "r1", 1, 1, 100),
                        org.assertj.core.groups.Tuple.tuple("1", "Java", "j1", 2, 2, 100)
                );
    }

    @Test
    void getSummaryReturnsZeroPercentWhenNoPublishedDocs() {
        when(docNodeMapper.selectList(any())).thenReturn(List.of());
        when(userReadProgressMapper.selectList(any())).thenReturn(List.of());

        ReadProgressSummaryVO summary = readProgressService.getSummary(1L);

        assertThat(summary.getReadDocCount()).isZero();
        assertThat(summary.getCompletedDocCount()).isZero();
        assertThat(summary.getTotalDocCount()).isZero();
        assertThat(summary.getOverallPercent()).isZero();
        assertThat(summary.getRecentReads()).isEmpty();
        assertThat(summary.getSectionProgress()).isEmpty();
    }
}
