package com.zhige.module.ai.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 按业务场景聚合的 Token 用量条目视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiSceneUsageItemVO {

    private String scene;
    private String sceneLabel;
    private long requestCount;
    private long promptTokens;
    private long completionTokens;
    private long totalTokens;
}
