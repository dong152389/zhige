package com.zhige.module.progress.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 用户阅读进度汇总统计视图对象。
 */
@Schema(description = "用户阅读进度汇总统计视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadProgressSummaryVO {

    /**
     * 已开始阅读的文档数量。
     */
    @Schema(description = "已开始阅读的文档数量", example = "15")
    private int readDocCount;

    /**
     * 已读完的文档数量。
     */
    @Schema(description = "已读完的文档数量", example = "8")
    private int completedDocCount;

    /**
     * 当前可见的可读文档总数。
     */
    @Schema(description = "当前可见的可读文档总数", example = "42")
    private int totalDocCount;

    /**
     * 全站整体阅读完成百分比（0-100）。
     */
    @Schema(description = "全站整体阅读完成百分比（0-100）", example = "36")
    private int overallPercent;

    /**
     * 最近阅读文档进度列表。
     */
    @Schema(description = "最近阅读文档进度列表")
    private List<ReadProgressItemVO> recentReads;

    /**
     * 各顶层栏目阅读进度列表。
     */
    @Schema(description = "各顶层栏目阅读进度列表")
    private List<SectionProgressVO> sectionProgress;
}
