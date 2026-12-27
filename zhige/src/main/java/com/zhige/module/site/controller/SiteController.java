package com.zhige.module.site.controller;

import com.zhige.common.api.Result;
import com.zhige.module.site.dto.UpdateSiteSettingsRequest;
import com.zhige.module.site.service.SiteConfigService;
import com.zhige.module.site.service.SiteHomeService;
import com.zhige.module.site.vo.HomeVO;
import com.zhige.module.site.vo.SiteInfoVO;
import com.zhige.security.UserContext;
import com.zhige.security.annotation.RequireAuth;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SiteController {

    private final SiteConfigService siteConfigService;
    private final SiteHomeService siteHomeService;

    @GetMapping("/site/info")
    public Result<SiteInfoVO> getSiteInfo() {
        return Result.ok(siteConfigService.getSiteInfo());
    }

    @RequireAuth
    @PutMapping("/site/settings")
    public Result<SiteInfoVO> updateSiteSettings(@Valid @RequestBody UpdateSiteSettingsRequest request) {
        return Result.ok(siteConfigService.updateSiteSettings(request));
    }

    @GetMapping("/home")
    public Result<HomeVO> getHome() {
        return Result.ok(siteHomeService.getHome(UserContext.getUserId() != null));
    }
}
