package com.zhige.module.ai.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 门户端可选对话模型下拉项视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "门户端可选对话模型下拉项视图对象")
public class AiChatModelOptionVO {

    /**
     * 模型配置 ID（字符串形式传递雪花主键）。
     */
    @Schema(description = "模型配置 ID（字符串形式传递雪花主键）", example = "1890000000000000001")
    private String id;

    /**
     * 模型展示名称。
     */
    @Schema(description = "模型展示名称", example = "GPT-4o Mini")
    private String name;

    /**
     * 供应商/协议标识。
     */
    @Schema(description = "供应商/协议标识", example = "openai")
    private String provider;

    /**
     * 模型标识名称（Model ID）。
     */
    @Schema(description = "模型标识名称（Model ID）", example = "gpt-4o-mini")
    private String modelName;

    /**
     * 是否为支持思考过程折叠的推理模型。
     */
    @Schema(description = "是否为支持思考过程折叠的推理模型", example = "false")
    private boolean supportsReasoning;

    /**
     * 是否为同类型默认主模型。
     */
    @Schema(description = "是否为同类型默认主模型", example = "true")
    @JsonProperty("isDefault")
    private boolean isDefault;
}
