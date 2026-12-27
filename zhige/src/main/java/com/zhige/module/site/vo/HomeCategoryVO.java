package com.zhige.module.site.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HomeCategoryVO {

    private String id;
    private String title;
    private String slug;
    private String nodeType;
    private int docCount;
    private String firstDocSlug;
}
