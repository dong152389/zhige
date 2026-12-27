package com.zhige.module.site.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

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
}
