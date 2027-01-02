package com.zhige.module.site.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 首页专题栏目展板视图对象。
 */
@Schema(description = "首页专题栏目展板视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HomeShowcaseSectionVO {

    /**
     * 专题节点 ID（字符串序列化）。
     */
    @Schema(description = "专题节点 ID（字符串序列化）", example = "1880000000000000101")
    private String id;

    /**
     * 专题名称。
     */
    @Schema(description = "专题名称", example = "Java 生态")
    private String title;

    /**
     * 专题路径标识（slug）。
     */
    @Schema(description = "专题路径标识（slug）", example = "java-ecosystem")
    private String slug;

    /**
     * 节点类型（DOC、GROUP 或 LINK）。
     */
    @Schema(description = "节点类型（DOC、GROUP 或 LINK）", example = "GROUP")
    private String nodeType;

    /**
     * 专题下首篇可读文档的 slug。
     */
    @Schema(description = "专题下首篇可读文档的 slug", example = "jdk-25-features")
    private String firstDocSlug;

    /**
     * 专题下可读文档总数。
     */
    @Schema(description = "专题下可读文档总数", example = "18")
    private int docCount;

    /**
     * 专题子目录摘要预览文案。
     */
    @Schema(description = "专题子目录摘要预览文案", example = "Spring Boot 4 · MyBatis-Plus · 并发编程")
    private String subPreview;

    /**
     * 专题下的子分组标签列表。
     */
    @Schema(description = "专题下的子分组标签列表")
    private List<ShowcaseSubGroupVO> subGroups;

    /**
     * 专题精选文档卡片列表。
     */
    @Schema(description = "专题精选文档卡片列表")
    private List<ShowcaseDocVO> featuredDocs;
}
