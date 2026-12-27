package com.zhige.module.site.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 首页专题栏目展板视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HomeShowcaseSectionVO {

    private String id;
    private String title;
    private String slug;
    private String nodeType;
    private String firstDocSlug;
    private int docCount;
    private String subPreview;
    private List<ShowcaseSubGroupVO> subGroups;
    private List<ShowcaseDocVO> featuredDocs;
}
