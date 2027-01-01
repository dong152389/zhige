package com.zhige.module.ai.vo;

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
public class AiUsageSummaryVO {

    private int days;
    private long todayTokens;
    private long todayRequests;
    private long last7dTokens;
    private long last7dRequests;
    private long last30dTokens;
    private long last30dRequests;
    private long periodTokens;
    private long periodRequests;
    private List<AiDailyUsageItemVO> dailyTrend;
    private List<AiModelUsageItemVO> byModel;
    private List<AiSceneUsageItemVO> byScene;
}
