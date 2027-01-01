package com.zhige.module.ai.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 模型连通性测试结果视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiModelTestResultVO {

    private boolean success;
    private long latencyMs;
    private String message;
    private Integer dimensions;
    private String replyPreview;
}
