package com.zhige.module.search.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 单条全文检索命中结果视图对象。
 */
@Schema(description = "单条全文检索命中结果视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchHitVO {

    /**
     * 命中文档节点 ID（字符串序列化）。
     */
    @Schema(description = "命中文档节点 ID（字符串序列化）", example = "1880000000000000201")
    private String docId;

    /**
     * 命中文档路径标识（slug）。
     */
    @Schema(description = "命中文档路径标识（slug）", example = "spring-boot-4-guide")
    private String slug;

    /**
     * 命中文档标题。
     */
    @Schema(description = "命中文档标题", example = "Spring Boot 4 升级实践")
    private String title;

    /**
     * 包含关键词上下文的纯文本摘要片段。
     */
    @Schema(description = "包含关键词上下文的纯文本摘要片段", example = "在 Spring Boot 4 中引入了模块化 Starter 约定...")
    private String snippet;

    /**
     * 文档可见性（PUBLIC 或 PRIVATE）。
     */
    @Schema(description = "文档可见性（PUBLIC 或 PRIVATE）", example = "PUBLIC")
    private String visibility;

    /**
     * 文档最近更新时间。
     */
    @Schema(description = "文档最近更新时间", example = "2026-01-15T10:35:00")
    private LocalDateTime updatedAt;
}
