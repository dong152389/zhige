package com.zhige.module.progress.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 顶层栏目阅读进度视图对象。
 */
@Schema(description = "顶层栏目阅读进度视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SectionProgressVO {

    /**
     * 顶层栏目节点 ID（字符串序列化）。
     */
    @Schema(description = "顶层栏目节点 ID（字符串序列化）", example = "1880000000000000101")
    private String sectionId;

    /**
     * 顶层栏目名称。
     */
    @Schema(description = "顶层栏目名称", example = "后端架构")
    private String sectionTitle;

    /**
     * 栏目下首篇可读文档路径标识（slug）。
     */
    @Schema(description = "栏目下首篇可读文档路径标识（slug）", example = "spring-boot-4-guide")
    private String firstDocSlug;

    /**
     * 该栏目已阅读的文档数量。
     */
    @Schema(description = "该栏目已阅读的文档数量", example = "5")
    private int readCount;

    /**
     * 该栏目可读文档总数。
     */
    @Schema(description = "该栏目可读文档总数", example = "12")
    private int totalCount;

    /**
     * 该栏目阅读进度百分比（0-100）。
     */
    @Schema(description = "该栏目阅读进度百分比（0-100）", example = "42")
    private int percent;
}
