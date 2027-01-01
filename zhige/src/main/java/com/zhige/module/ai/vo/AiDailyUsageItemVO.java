package com.zhige.module.ai.vo;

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
public class AiDailyUsageItemVO {

    private String date;
    private long requestCount;
    private long promptTokens;
    private long completionTokens;
    private long totalTokens;
}
