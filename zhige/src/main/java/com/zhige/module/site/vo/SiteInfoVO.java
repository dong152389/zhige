package com.zhige.module.site.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 站点基本信息与站长公开资料视图对象。
 */
@Schema(description = "站点基本信息与站长公开资料视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SiteInfoVO {

    /**
     * 站点名称。
     */
    @Schema(description = "站点名称", example = "知阁")
    private String title;

    /**
     * 站点标语或副标题。
     */
    @Schema(description = "站点标语或副标题", example = "极简个人知识库与技术博客")
    private String tagline;

    /**
     * 单张图片上传体积上限（MB）。
     */
    @Schema(description = "单张图片上传体积上限（MB）", example = "10")
    private int uploadMaxImageMb;

    /**
     * 站长公开昵称。
     */
    @Schema(description = "站长公开昵称", example = "知阁站长")
    private String ownerNickname;

    /**
     * 站长头像访问地址。
     */
    @Schema(description = "站长头像访问地址", example = "/api/v1/files/avatar.png")
    private String ownerAvatarUrl;

    /**
     * 站长公开简介。
     */
    @Schema(description = "站长公开简介", example = "记录技术沉淀与工程实践")
    private String ownerBio;

    /**
     * 顶栏自定义外链列表。
     */
    @Schema(description = "顶栏自定义外链列表")
    @Builder.Default
    private List<SiteNavLinkVO> navLinks = List.of();

    /**
     * 顶栏自定义展示与排序的一级专题 ID 列表；为 {@code null} 时表示自动跟随目录树默认顺序。
     */
    @Schema(description = "顶栏自定义展示与排序的一级专题 ID 列表（为 null 时自动跟随目录树默认顺序）")
    private List<String> navSectionIds;
}
