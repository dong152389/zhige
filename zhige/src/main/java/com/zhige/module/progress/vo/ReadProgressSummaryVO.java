package com.zhige.module.progress.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadProgressSummaryVO {

    private int readDocCount;
    private int completedDocCount;
    private int totalDocCount;
    private int overallPercent;
    private List<ReadProgressItemVO> recentReads;
    private List<SectionProgressVO> sectionProgress;
}
