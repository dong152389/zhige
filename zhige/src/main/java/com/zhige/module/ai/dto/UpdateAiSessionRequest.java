package com.zhige.module.ai.dto;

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
public class UpdateAiSessionRequest {

    /**
     * 会话新标题。
     */
    @Size(max = 128, message = "会话标题不能超过 128 个字符")
    private String title;

    /**
     * 更新后的首选 Chat 模型配置 ID。
     */
    private String modelConfigId;

    /**
     * 是否仅基于知识库回答。
     */
    private Boolean strictKbOnly;
}
