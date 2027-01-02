package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 对话单条消息视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "AI 对话单条消息视图对象")
public class AiMessageVO {

    /**
     * 消息 ID（字符串形式传递雪花主键）。
     */
    @Schema(description = "消息 ID（字符串形式传递雪花主键）", example = "1890000000000000301")
    private String id;

    /**
     * 所属会话 ID。
     */
    @Schema(description = "所属会话 ID", example = "1890000000000000100")
    private String sessionId;

    /**
     * 消息角色：USER（用户）或 ASSISTANT（AI 助手）。
     */
    @Schema(description = "消息角色：USER（用户）或 ASSISTANT（AI 助手）", example = "ASSISTANT", allowableValues = {"USER", "ASSISTANT"})
    private String role;

    /**
     * 消息正文内容（Markdown 文本）。
     */
    @Schema(description = "消息正文内容（Markdown 文本）", example = "根据站内文档《Spring Boot 4 迁移指南》，默认 JSON 引擎已切换为 Jackson 3。")
    private String content;

    /**
     * 推理模型的思考过程内容（非推理模型为空）。
     */
    @Schema(description = "推理模型的思考过程内容（非推理模型为空）", example = "先检索站内关于 Spring Boot 4 的相关文档...")
    private String reasoningContent;

    /**
     * 回答引用的来源片段列表。
     */
    @Schema(description = "回答引用的来源片段列表")
    private List<AiCitationVO> citations;

    /**
     * Agent 工具调用步骤记录列表。
     */
    @Schema(description = "Agent 工具调用步骤记录列表")
    private List<AiToolStepVO> toolSteps;

    /**
     * 实际使用的 Chat 模型配置 ID。
     */
    @Schema(description = "实际使用的 Chat 模型配置 ID", example = "1890000000000000001")
    private String modelConfigId;

    /**
     * 实际使用的模型标识名称。
     */
    @Schema(description = "实际使用的模型标识名称", example = "gpt-4o-mini")
    private String modelName;

    /**
     * 输入 Prompt Token 数。
     */
    @Schema(description = "输入 Prompt Token 数", example = "1240")
    private int promptTokens;

    /**
     * 输出 Completion Token 数。
     */
    @Schema(description = "输出 Completion Token 数", example = "380")
    private int completionTokens;

    /**
     * 总 Token 消耗数。
     */
    @Schema(description = "总 Token 消耗数", example = "1620")
    private int totalTokens;

    /**
     * 消息状态：COMPLETED（已完成）/ STOPPED（已停止）/ FAILED（失败）。
     */
    @Schema(description = "消息状态：COMPLETED（已完成）/ STOPPED（已停止）/ FAILED（失败）", example = "COMPLETED", allowableValues = {"COMPLETED", "STOPPED", "FAILED"})
    private String status;

    /**
     * 消息创建时间。
     */
    @Schema(description = "消息创建时间", example = "2026-04-01T12:00:05")
    private LocalDateTime createdAt;
}
