package com.zhige.module.progress.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 单篇文档阅读进度视图对象。
 */
@Schema(description = "单篇文档阅读进度视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReadProgressItemVO {

    /**
     * 文档节点 ID（字符串序列化）。
     */
    @Schema(description = "文档节点 ID（字符串序列化）", example = "1880000000000000201")
    private String docId;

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
     * 所属顶层栏目名称。
     */
    @Schema(description = "所属顶层栏目名称", example = "后端架构")
    private String sectionTitle;

    /**
     * 阅读进度百分比（0-100）。
     */
    @Schema(description = "阅读进度百分比（0-100）", example = "80")
    private int progressPercent;

    /**
     * 最近阅读停留的章节锚点 ID。
     */
    @Schema(description = "最近阅读停留的章节锚点 ID", example = "heading-migration")
    private String lastHeadingId;

    /**
     * 累计阅读次数。
     */
    @Schema(description = "累计阅读次数", example = "3")
    private int readCount;

    /**
     * 最近阅读时间。
     */
    @Schema(description = "最近阅读时间", example = "2026-01-15T20:15:00")
    private LocalDateTime lastReadAt;
}
