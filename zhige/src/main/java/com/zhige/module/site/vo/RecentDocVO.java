package com.zhige.module.site.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 首页最新文章列表项视图对象。
 */
@Schema(description = "首页最新文章列表项视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecentDocVO {

    /**
     * 文档节点 ID（字符串序列化）。
     */
    @Schema(description = "文档节点 ID（字符串序列化）", example = "1880000000000000201")
    private String id;

    /**
     * 文档路径标识（slug）。
     */
    @Schema(description = "文档路径标识（slug）", example = "spring-boot-4-guide")
    private String slug;

    /**
     * 文档标题。
     */
    @Schema(description = "文档标题", example = "Spring Boot 4 升级实践")
    private String title;

    /**
     * 文档纯文本摘要。
     */
    @Schema(description = "文档纯文本摘要", example = "梳理 Spring Boot 4 与 Jackson 3 迁移过程中的核心变化...")
    private String excerpt;

    /**
     * 文档可见性（PUBLIC 或 PRIVATE）。
     */
    @Schema(description = "文档可见性（PUBLIC 或 PRIVATE）", example = "PUBLIC")
    private String visibility;

    /**
     * 文章分类名称。
     */
    @Schema(description = "文章分类名称", example = "后端开发")
    private String category;

    /**
     * 文章标签列表。
     */
    @Schema(description = "文章标签列表")
    private List<String> tags;

    /**
     * 父级目录标题路径。
     */
    @Schema(description = "父级目录标题路径")
    private List<String> parentPath;

    /**
     * 文档统计字数。
     */
    @Schema(description = "文档统计字数", example = "2350")
    private int wordCount;

    /**
     * 最近一次发布时间。
     */
    @Schema(description = "最近一次发布时间", example = "2026-01-15T10:30:00")
    private LocalDateTime lastPublishedAt;

    /**
     * 文档记录最近更新时间。
     */
    @Schema(description = "文档记录最近更新时间", example = "2026-01-15T10:35:00")
    private LocalDateTime updatedAt;
}
