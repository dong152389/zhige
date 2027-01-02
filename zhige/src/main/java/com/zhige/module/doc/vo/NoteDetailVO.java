package com.zhige.module.doc.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 文档阅读页详情视图对象，承载正文、目录大纲、分类标签、面包屑及上下篇导航。
 */
@Schema(description = "文档阅读页详情视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NoteDetailVO {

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
     * 文档正文 Markdown 内容（已发布文档返回发布内容，未发布草稿仅站长可见）。
     */
    @Schema(description = "文档正文 Markdown 内容（已发布文档返回发布内容，未发布草稿仅站长可见）", example = "## 背景\n\n...")
    private String content;

    /**
     * 文档右侧大纲（TOC）列表。
     */
    @Schema(description = "文档右侧大纲（TOC）列表")
    private List<TocItemVO> toc;

    /**
     * 文档可见性（PUBLIC 或 PRIVATE）。
     */
    @Schema(description = "文档可见性（PUBLIC 或 PRIVATE）", example = "PUBLIC")
    private String visibility;

    /**
     * 文档分类名称。
     */
    @Schema(description = "文档分类名称", example = "后端开发")
    private String category;

    /**
     * 文档标签列表。
     */
    @Schema(description = "文档标签列表")
    private List<String> tags;

    /**
     * 是否已发布。
     */
    @Schema(description = "是否已发布", example = "true")
    @JsonProperty("isPublished")
    private boolean isPublished;

    /**
     * 是否存在尚未发布的草稿改动。
     */
    @Schema(description = "是否存在尚未发布的草稿改动", example = "false")
    private boolean hasUnpublishedChanges;

    /**
     * 当前最新已发布版本号。
     */
    @Schema(description = "当前最新已发布版本号", example = "3")
    private int currentVersionNo;

    /**
     * 文档字数统计。
     */
    @Schema(description = "文档字数统计", example = "2350")
    private int wordCount;

    /**
     * 文档摘要文本。
     */
    @Schema(description = "文档摘要文本", example = "梳理 Spring Boot 4 核心变化与迁移经验...")
    private String excerpt;

    /**
     * 最近一次发布时间。
     */
    @Schema(description = "最近一次发布时间", example = "2026-01-15T10:30:00")
    private LocalDateTime lastPublishedAt;

    /**
     * 节点记录最近更新时间。
     */
    @Schema(description = "节点记录最近更新时间", example = "2026-01-15T10:35:00")
    private LocalDateTime updatedAt;

    /**
     * 顶部面包屑导航路径。
     */
    @Schema(description = "顶部面包屑导航路径")
    private List<DocBreadcrumbVO> breadcrumbs;

    /**
     * 上一篇可读文档导航链接。
     */
    @Schema(description = "上一篇可读文档导航链接")
    private DocNavLinkVO prevDoc;

    /**
     * 下一篇可读文档导航链接。
     */
    @Schema(description = "下一篇可读文档导航链接")
    private DocNavLinkVO nextDoc;
}
