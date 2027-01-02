package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * AI 对话会话概要视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "AI 对话会话概要视图对象")
public class AiSessionVO {

    /**
     * 会话 ID（字符串形式传递雪花主键）。
     */
    @Schema(description = "会话 ID（字符串形式传递雪花主键）", example = "1890000000000000100")
    private String id;

    /**
     * 会话标题。
     */
    @Schema(description = "会话标题", example = "Spring Boot 4 迁移问题")
    private String title;

    /**
     * 问答作用域：DOC（当前文章）或 ALL（全部知识库）。
     */
    @Schema(description = "问答作用域：DOC（当前文章）或 ALL（全部知识库）", example = "ALL", allowableValues = {"DOC", "ALL"})
    private String scopeType;

    /**
     * 绑定文档 ID（仅 {@code DOC} 模式有值）。
     */
    @Schema(description = "绑定文档 ID（仅 DOC 模式有值）", example = "1890000000000000200")
    private String docId;

    /**
     * 绑定文档 Slug。
     */
    @Schema(description = "绑定文档 Slug", example = "spring-boot-4-migration")
    private String docSlug;

    /**
     * 绑定文档标题。
     */
    @Schema(description = "绑定文档标题", example = "Spring Boot 4 迁移指南")
    private String docTitle;

    /**
     * 首选 Chat 模型配置 ID。
     */
    @Schema(description = "首选 Chat 模型配置 ID", example = "1890000000000000001")
    private String modelConfigId;

    /**
     * 是否仅基于知识库回答。
     */
    @Schema(description = "是否仅基于知识库回答", example = "true")
    private boolean strictKbOnly;

    /**
     * 最近一条消息时间。
     */
    @Schema(description = "最近一条消息时间", example = "2026-04-01T12:05:00")
    private LocalDateTime lastMessageAt;
}
