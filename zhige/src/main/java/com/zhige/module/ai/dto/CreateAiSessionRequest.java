package com.zhige.module.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 创建 AI 对话会话请求参数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "创建 AI 对话会话请求参数")
public class CreateAiSessionRequest {

    /**
     * 可选会话标题。
     */
    @Schema(description = "可选会话标题（最多 128 个字符）", example = "Spring Boot 4 迁移问题", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 128, message = "会话标题不能超过 128 个字符")
    private String title;

    /**
     * 问答作用域：DOC 或 ALL。
     */
    @Schema(description = "问答作用域：DOC（当前文章）或 ALL（全部知识库）", example = "ALL", allowableValues = {"DOC", "ALL"}, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String scopeType;

    /**
     * 绑定文档 ID（字符串形式传递雪花主键）。
     */
    @Schema(description = "绑定文档 ID（字符串形式传递雪花主键）", example = "1890000000000000200", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String docId;

    /**
     * 首选 Chat 模型配置 ID。
     */
    @Schema(description = "首选 Chat 模型配置 ID", example = "1890000000000000001", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String modelConfigId;

    /**
     * 是否仅基于知识库回答。
     */
    @Schema(description = "是否仅基于知识库回答", example = "true", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private Boolean strictKbOnly;
}
