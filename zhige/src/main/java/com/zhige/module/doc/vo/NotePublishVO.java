package com.zhige.module.doc.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 文档发布操作返回视图对象。
 */
@Schema(description = "文档发布操作返回视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotePublishVO {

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
     * 本次发布生成的新版本号。
     */
    @Schema(description = "本次发布生成的新版本号", example = "4")
    private int versionNo;

    /**
     * 发布正文的统计字数。
     */
    @Schema(description = "发布正文的统计字数", example = "2480")
    private int wordCount;

    /**
     * 发布正文提取的纯文本摘要。
     */
    @Schema(description = "发布正文提取的纯文本摘要", example = "梳理 Spring Boot 4 升级步骤与注意事项...")
    private String excerpt;

    /**
     * 本次发布时间。
     */
    @Schema(description = "本次发布时间", example = "2026-01-15T11:00:00")
    private LocalDateTime lastPublishedAt;

    /**
     * 发布时提取并落库的 TOC 大纲列表。
     */
    @Schema(description = "发布时提取并落库的 TOC 大纲列表")
    private List<TocItemVO> publishedToc;
}
