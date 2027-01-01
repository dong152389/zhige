package com.zhige.module.ai.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 按模型聚合的 Token 用量条目视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiModelUsageItemVO {

    private String modelConfigId;
    private String modelName;
    private String provider;
    private String modelType;
    private long requestCount;
    private long promptTokens;
    private long completionTokens;
    private long totalTokens;
}
