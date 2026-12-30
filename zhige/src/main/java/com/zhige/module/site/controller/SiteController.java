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
import com.zhige.security.annotation.RequireAdmin;
import com.zhige.security.annotation.RequireAuth;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;

/**
 * 站点配置与首页聚合接口控制器，提供站点信息读取与更新、首页导览与文章筛选分页能力。
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SiteController {

    private final SiteConfigService siteConfigService;
    private final SiteHomeService siteHomeService;

    /**
     * 获取当前站点的基础展示信息；未登录仅返回站点名称、标语等登录页所需品牌信息，不泄露自定义导航配置。
     *
     * @return 站点信息视图对象
     */
    @GetMapping("/site/info")
    public Result<SiteInfoVO> getSiteInfo() {
        SiteInfoVO info = siteConfigService.getSiteInfo();
        if (UserContext.getUserId() == null && info != null) {
            return Result.ok(SiteInfoVO.builder()
                    .title(info.getTitle())
                    .tagline(info.getTagline())
                    .uploadMaxImageMb(info.getUploadMaxImageMb())
                    .ownerNickname(info.getOwnerNickname())
                    .ownerAvatarUrl(info.getOwnerAvatarUrl())
                    .ownerBio(info.getOwnerBio())
                    .navLinks(Collections.emptyList())
                    .navSectionIds(null)
                    .build());
        }
        return Result.ok(info);
    }

    /**
     * 更新站点名称、标语、上传大小上限及顶栏自定义外链配置（仅管理员可操作）。
     *
     * @param request 站点设置更新请求体
     * @return 更新后的站点信息视图对象
     */
    @RequireAdmin
    @PutMapping("/site/settings")
    public Result<SiteInfoVO> updateSiteSettings(@Valid @RequestBody UpdateSiteSettingsRequest request) {
        return Result.ok(siteConfigService.updateSiteSettings(request));
    }

    /**
     * 获取首页聚合数据，包括站点信息、顶层栏目导览、专题展板、分类标签统计及最新文章列表（需登录后访问；仅管理员可见私密内容）。
     *
     * @return 首页聚合视图对象
     */
    @RequireAuth
    @GetMapping("/home")
    public Result<HomeVO> getHome() {
        return Result.ok(siteHomeService.getHome(UserContext.isAdmin()));
    }

    /**
     * 按顶层栏目或子分组查询首页专题展板的文档列表（需登录后访问；仅管理员可见私密内容）。
     *
     * @param sectionId  顶层栏目节点 ID
     * @param subGroupId 可选的子分组节点 ID
     * @param limit      返回文档数量上限
     * @return 专题文档卡片视图列表
     */
    @RequireAuth
    @GetMapping("/home/section-docs")
    public Result<List<ShowcaseDocVO>> listSectionDocs(
            @RequestParam("sectionId") Long sectionId,
            @RequestParam(value = "subGroupId", required = false) Long subGroupId,
            @RequestParam(defaultValue = "6") int limit
    ) {
        return Result.ok(siteHomeService.listSectionDocs(
                sectionId, subGroupId, limit, UserContext.isAdmin()));
    }

    /**
     * 按文章分类与标签筛选并分页查询首页已发布文章列表（需登录后访问；仅管理员可见私密内容）。
     *
     * @param category 可选的文章分类名称
     * @param tag      可选的标签名称
     * @param page     页码（从 1 开始）
     * @param size     每页条数
     * @return 最新文章分页视图对象
     */
    @RequireAuth
    @GetMapping("/home/articles")
    public Result<PageVO<RecentDocVO>> listHomeArticles(
            @RequestParam(value = "category", required = false) String category,
            @RequestParam(value = "tag", required = false) String tag,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "12") int size
    ) {
        return Result.ok(siteHomeService.listHomeArticles(category, tag, page, size, UserContext.isAdmin()));
    }
}
