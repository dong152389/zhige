package com.zhige.module.site.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 首页专题展板下的子分组标签视图对象。
 */
@Schema(description = "首页专题展板子分组标签视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShowcaseSubGroupVO {

    /**
     * 子分组节点 ID（字符串序列化）。
     */
    @Schema(description = "子分组节点 ID（字符串序列化）", example = "1880000000000000110")
    private String id;

    /**
     * 子分组标题。
     */
    @Schema(description = "子分组标题", example = "并发编程")
    private String title;

    /**
     * 子分组路径标识（slug）。
     */
    @Schema(description = "子分组路径标识（slug）", example = "concurrency")
    private String slug;

    /**
     * 子分组下已发布且可见的文档数量。
     */
    @Schema(description = "子分组下已发布且可见的文档数量", example = "6")
    private int docCount;

    /**
     * 子分组下首篇可读文档的 slug。
     */
    @Schema(description = "子分组下首篇可读文档的 slug", example = "jdk-25-virtual-threads")
    private String firstDocSlug;
}
