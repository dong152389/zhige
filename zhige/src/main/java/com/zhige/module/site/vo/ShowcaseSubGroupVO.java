package com.zhige.module.site.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 首页专题展板下的子分组标签视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShowcaseSubGroupVO {

    private String id;
    private String title;
    private String slug;
    private int docCount;
    private String firstDocSlug;
}
