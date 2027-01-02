package com.zhige.module.site.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 首页完整聚合响应视图对象。
 */
@Schema(description = "首页完整聚合响应视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HomeVO {

    /**
     * 站点基础信息与站长公开资料。
     */
    @Schema(description = "站点基础信息与站长公开资料")
    private SiteInfoVO site;

    /**
     * 全站首篇可读文档路径标识（slug）。
     */
    @Schema(description = "全站首篇可读文档路径标识（slug）", example = "welcome")
    private String firstDocSlug;

    /**
     * 当前访问者可见的已发布文档总数。
     */
    @Schema(description = "当前访问者可见的已发布文档总数", example = "42")
    private int totalPublishedDocs;

    /**
     * 顶层目录分类导览卡片列表。
     */
    @Schema(description = "顶层目录分类导览卡片列表")
    private List<HomeCategoryVO> topCategories;

    /**
     * 首页专题栏目展板列表。
     */
    @Schema(description = "首页专题栏目展板列表")
    private List<HomeShowcaseSectionVO> showcaseSections;

    /**
     * 文章分类及对应篇数统计列表。
     */
    @Schema(description = "文章分类及对应篇数统计列表")
    private List<TaxonomyCountVO> articleCategories;

    /**
     * 标签云及对应篇数统计列表。
     */
    @Schema(description = "标签云及对应篇数统计列表")
    private List<TaxonomyCountVO> tagCloud;

    /**
     * 最新发布的文章列表。
     */
    @Schema(description = "最新发布的文章列表")
    private List<RecentDocVO> recentDocs;
}
