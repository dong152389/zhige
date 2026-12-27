package com.zhige.module.site.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 首页完整聚合响应视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HomeVO {

    private SiteInfoVO site;
    private String firstDocSlug;
    private int totalPublishedDocs;
    private List<HomeCategoryVO> topCategories;
    private List<HomeShowcaseSectionVO> showcaseSections;
    private List<TaxonomyCountVO> articleCategories;
    private List<TaxonomyCountVO> tagCloud;
    private List<RecentDocVO> recentDocs;
}
