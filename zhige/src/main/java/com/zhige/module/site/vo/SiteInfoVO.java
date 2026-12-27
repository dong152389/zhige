package com.zhige.module.site.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 站点基本信息与站长公开资料视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteInfoVO {

    private String title;
    private String tagline;
    private int uploadMaxImageMb;
    private String ownerNickname;
    private String ownerAvatarUrl;
    private String ownerBio;
    @Builder.Default
    private List<SiteNavLinkVO> navLinks = List.of();
}
