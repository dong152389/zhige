package com.zhige.module.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 发起流式 AI 知识库问答请求参数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "发起流式 AI 知识库问答请求参数")
public class AiChatStreamRequest {

    /**
     * 已有会话 ID；为空时自动创建新会话。
     */
    @Schema(description = "已有会话 ID；为空时自动创建新会话", example = "1890000000000000100", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String sessionId;

    /**
     * 问答作用域：DOC 或 ALL。
     */
    @Schema(description = "问答作用域：DOC（当前文章）或 ALL（全部知识库）", example = "ALL", allowableValues = {"DOC", "ALL"}, requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String scopeType;

    /**
     * 当前文章模式绑定的文档 ID。
     */
    @Schema(description = "当前文章模式绑定的文档 ID（字符串形式传递雪花主键）", example = "1890000000000000200", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String docId;

    /**
     * 指定使用的 Chat 模型配置 ID。
     */
    @Schema(description = "指定使用的 Chat 模型配置 ID", example = "1890000000000000001", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String modelConfigId;

    /**
     * 是否仅基于知识库内容作答。
     */
    @Schema(description = "是否仅基于知识库内容作答", example = "true", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private Boolean strictKbOnly;

    /**
     * 用户本轮提问内容。
     */
    @Schema(description = "用户本轮提问内容（最多 4000 个字符）", example = "请总结这篇文章的核心架构设计", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "提问内容不能为空")
    @Size(max = 4000, message = "单次提问不能超过 4000 个字符")
    private String message;

    /**
     * 可选：待重新生成的助手消息 ID（或触发重新生成最近一轮问答）。
     */
    @Schema(description = "可选：待重新生成的助手消息 ID（或触发重新生成最近一轮问答）", example = "1890000000000000301", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String regenerateMessageId;
}
