package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 每日 Token 用量趋势统计点视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "每日 Token 用量趋势统计点视图对象")
public class AiDailyUsageItemVO {

    /**
     * 统计日期（yyyy-MM-dd）。
     */
    @Schema(description = "统计日期（yyyy-MM-dd）", example = "2026-04-01")
    private String date;

    /**
     * 当日 AI 请求次数。
     */
    @Schema(description = "当日 AI 请求次数", example = "42")
    private long requestCount;

    /**
     * 当日输入 Prompt Token 总数。
     */
    @Schema(description = "当日输入 Prompt Token 总数", example = "18500")
    private long promptTokens;

    /**
     * 当日输出 Completion Token 总数。
     */
    @Schema(description = "当日输出 Completion Token 总数", example = "6200")
    private long completionTokens;

    /**
     * 当日消耗 Token 总数。
     */
    @Schema(description = "当日消耗 Token 总数", example = "24700")
    private long totalTokens;
}
