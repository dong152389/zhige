package com.zhige.module.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 更新 AI 对话会话请求参数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "更新 AI 对话会话请求参数")
public class UpdateAiSessionRequest {

    /**
     * 会话新标题。
     */
    @Schema(description = "会话新标题（最多 128 个字符）", example = "更新后的会话标题", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 128, message = "会话标题不能超过 128 个字符")
    private String title;

    /**
     * 更新后的首选 Chat 模型配置 ID。
     */
    @Schema(description = "更新后的首选 Chat 模型配置 ID", example = "1890000000000000001", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String modelConfigId;

    /**
     * 是否仅基于知识库回答。
     */
    @Schema(description = "是否仅基于知识库回答", example = "false", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private Boolean strictKbOnly;
}
