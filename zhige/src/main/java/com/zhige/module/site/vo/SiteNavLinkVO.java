package com.zhige.module.site.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 站点顶栏自定义外链视图对象。
 */
@Schema(description = "站点顶栏自定义外链视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteNavLinkVO {

    /**
     * 导航外链显示名称。
     */
    @Schema(description = "导航外链显示名称", example = "GitHub")
    private String title;

    /**
     * 导航外链跳转地址。
     */
    @Schema(description = "导航外链跳转地址", example = "https://github.com/example")
    private String url;
}
