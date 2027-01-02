package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 管理后台 AI 用量统计汇总视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "管理后台 AI 用量统计汇总视图对象")
public class AiUsageSummaryVO {

    /**
     * 当前查询统计周期天数。
     */
    @Schema(description = "当前查询统计周期天数", example = "30")
    private int days;

    /**
     * 今日 Token 消耗总数。
     */
    @Schema(description = "今日 Token 消耗总数", example = "24700")
    private long todayTokens;

    /**
     * 今日请求总次数。
     */
    @Schema(description = "今日请求总次数", example = "42")
    private long todayRequests;

    /**
     * 近 7 日 Token 消耗总数。
     */
    @Schema(description = "近 7 日 Token 消耗总数", example = "168000")
    private long last7dTokens;

    /**
     * 近 7 日请求总次数。
     */
    @Schema(description = "近 7 日请求总次数", example = "285")
    private long last7dRequests;

    /**
     * 近 30 日 Token 消耗总数。
     */
    @Schema(description = "近 30 日 Token 消耗总数", example = "692000")
    private long last30dTokens;

    /**
     * 近 30 日请求总次数。
     */
    @Schema(description = "近 30 日请求总次数", example = "1140")
    private long last30dRequests;

    /**
     * 当前统计周期内 Token 消耗总数。
     */
    @Schema(description = "当前统计周期内 Token 消耗总数", example = "692000")
    private long periodTokens;

    /**
     * 当前统计周期内请求总次数。
     */
    @Schema(description = "当前统计周期内请求总次数", example = "1140")
    private long periodRequests;

    /**
     * 每日 Token 用量趋势列表。
     */
    @Schema(description = "每日 Token 用量趋势列表")
    private List<AiDailyUsageItemVO> dailyTrend;

    /**
     * 按模型聚合的 Token 用量列表。
     */
    @Schema(description = "按模型聚合的 Token 用量列表")
    private List<AiModelUsageItemVO> byModel;

    /**
     * 按业务场景聚合的 Token 用量列表。
     */
    @Schema(description = "按业务场景聚合的 Token 用量列表")
    private List<AiSceneUsageItemVO> byScene;
}
