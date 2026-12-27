package com.zhige.module.site.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 站点顶栏自定义外链视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteNavLinkVO {

    private String title;
    private String url;
}
