package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "按业务场景聚合的 Token 用量条目视图对象")
public class AiSceneUsageItemVO {

    /**
     * 业务场景编码：CHAT / REWRITE / EMBEDDING / QUERY_EMBEDDING / RERANK / TEST。
     */
    @Schema(description = "业务场景编码：CHAT / REWRITE / EMBEDDING / QUERY_EMBEDDING / RERANK / TEST", example = "CHAT", allowableValues = {"CHAT", "REWRITE", "EMBEDDING", "QUERY_EMBEDDING", "RERANK", "TEST"})
    private String scene;

    /**
     * 业务场景中文展示标签。
     */
    @Schema(description = "业务场景中文展示标签", example = "知识库对话")
    private String sceneLabel;

    /**
     * 统计周期内调用次数。
     */
    @Schema(description = "统计周期内调用次数", example = "96")
    private long requestCount;

    /**
     * 统计周期内输入 Prompt Token 总数。
     */
    @Schema(description = "统计周期内输入 Prompt Token 总数", example = "42000")
    private long promptTokens;

    /**
     * 统计周期内输出 Completion Token 总数。
     */
    @Schema(description = "统计周期内输出 Completion Token 总数", example = "15200")
    private long completionTokens;

    /**
     * 统计周期内消耗 Token 总数。
     */
    @Schema(description = "统计周期内消耗 Token 总数", example = "57200")
    private long totalTokens;
}
