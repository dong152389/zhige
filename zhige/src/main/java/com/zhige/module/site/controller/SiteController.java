package com.zhige.module.site.controller;

import com.zhige.common.api.PageVO;
import com.zhige.common.api.Result;
import com.zhige.module.site.dto.UpdateSiteSettingsRequest;
import com.zhige.module.site.service.SiteConfigService;
import com.zhige.module.site.service.SiteHomeService;
import com.zhige.module.site.vo.HomeVO;
import com.zhige.module.site.vo.RecentDocVO;
import com.zhige.module.site.vo.ShowcaseDocVO;
import com.zhige.module.site.vo.SiteInfoVO;
import com.zhige.security.UserContext;
import com.zhige.security.annotation.RequireAuth;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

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

    @GetMapping("/home/section-docs")
    public Result<List<ShowcaseDocVO>> listSectionDocs(
            @RequestParam("sectionId") Long sectionId,
            @RequestParam(value = "subGroupId", required = false) Long subGroupId,
            @RequestParam(defaultValue = "6") int limit
    ) {
        return Result.ok(siteHomeService.listSectionDocs(
                sectionId, subGroupId, limit, UserContext.getUserId() != null));
    }

    @GetMapping("/home/articles")
    public Result<PageVO<RecentDocVO>> listHomeArticles(
            @RequestParam(value = "category", required = false) String category,
            @RequestParam(value = "tag", required = false) String tag,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "12") int size
    ) {
        return Result.ok(siteHomeService.listHomeArticles(category, tag, page, size, UserContext.getUserId() != null));
    }
}
