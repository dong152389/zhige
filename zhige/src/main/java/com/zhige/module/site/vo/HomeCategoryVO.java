package com.zhige.module.site.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 首页顶层目录分类导览卡片视图对象。
 */
@Schema(description = "首页顶层目录分类导览卡片视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HomeCategoryVO {

    /**
     * 顶层目录节点 ID（字符串序列化）。
     */
    @Schema(description = "顶层目录节点 ID（字符串序列化）", example = "1880000000000000101")
    private String id;

    /**
     * 分类目录标题。
     */
    @Schema(description = "分类目录标题", example = "后端架构")
    private String title;

    /**
     * 分类目录路径标识（slug）。
     */
    @Schema(description = "分类目录路径标识（slug）", example = "backend-architecture")
    private String slug;

    /**
     * 节点类型（DOC、GROUP 或 LINK）。
     */
    @Schema(description = "节点类型（DOC、GROUP 或 LINK）", example = "GROUP")
    private String nodeType;

    /**
     * 该目录下已发布且当前可见的文档数量。
     */
    @Schema(description = "该目录下已发布且当前可见的文档数量", example = "12")
    private int docCount;

    /**
     * 该目录下首篇可读文档的 slug。
     */
    @Schema(description = "该目录下首篇可读文档的 slug", example = "spring-boot-4-notes")
    private String firstDocSlug;
}
