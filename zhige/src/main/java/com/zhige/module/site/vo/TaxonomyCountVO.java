package com.zhige.module.site.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文章分类或标签的聚合计数视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaxonomyCountVO {

    private String name;
    private int count;
}
