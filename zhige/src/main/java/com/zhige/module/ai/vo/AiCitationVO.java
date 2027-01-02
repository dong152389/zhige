package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 回答引用来源片段视图对象（统一支持站内知识库笔记与 Tavily 联网网页来源）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "AI 回答引用来源片段视图对象（统一支持站内知识库笔记与 Tavily 联网网页来源）")
public class AiCitationVO {

    /**
     * 引用来源类型：{@code NOTE}（站内笔记，旧数据为空时默认视为站内笔记）或 {@code WEB}（联网网页）。
     */
    @Schema(description = "引用来源类型：NOTE（站内笔记）或 WEB（联网网页）", example = "NOTE", allowableValues = {"NOTE", "WEB"})
    private String sourceType;

    /**
     * 引用的站内文档 ID（仅 {@code NOTE} 类型有值）。
     */
    @Schema(description = "引用的站内文档 ID（仅 NOTE 类型有值）", example = "1890000000000000200")
    private String docId;

    /**
     * 引用的站内文档 Slug（仅 {@code NOTE} 类型有值）。
     */
    @Schema(description = "引用的站内文档 Slug（仅 NOTE 类型有值）", example = "spring-boot-4-migration")
    private String docSlug;

    /**
     * 引用来源标题（站内笔记标题或网页标题）。
     */
    @Schema(description = "引用来源标题（站内笔记标题或网页标题）", example = "Spring Boot 4 迁移指南")
    private String docTitle;

    /**
     * 命中分块对应的标题锚点 ID（仅 {@code NOTE} 类型有值）。
     */
    @Schema(description = "命中分块对应的标题锚点 ID（仅 NOTE 类型有值）", example = "jackson-3-changes")
    private String headingId;

    /**
     * 命中分块对应的层级标题路径。
     */
    @Schema(description = "命中分块对应的层级标题路径", example = "依赖升级 > Jackson 3 变更")
    private String headingPath;

    /**
     * 联网网页引用对应的外部访问链接（仅 {@code WEB} 类型有值）。
     */
    @Schema(description = "联网网页引用对应的外部访问链接（仅 WEB 类型有值）", example = "https://example.com/article")
    private String url;

    /**
     * 命中的内容摘要片段。
     */
    @Schema(description = "命中的内容摘要片段", example = "Spring Boot 4 默认使用 Jackson 3...")
    private String snippet;

    /**
     * 检索相关度得分。
     */
    @Schema(description = "检索相关度得分", example = "0.87")
    private Double score;
}
