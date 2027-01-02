package com.zhige.module.site.dto;

import com.zhige.module.site.vo.SiteNavLinkVO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 更新站点全局设置的请求 DTO。
 */
@Schema(description = "更新站点全局设置请求参数")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateSiteSettingsRequest {

    /**
     * 站点名称。
     */
    @Schema(description = "站点名称（不超过 64 个字符）", example = "知阁", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "站点名称不能为空")
    @Size(max = 64, message = "站点名称不能超过 64 个字符")
    private String title;

    /**
     * 站点标语或副标题。
     */
    @Schema(description = "站点标语或副标题（不超过 256 个字符）", example = "极简个人知识库与技术博客", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 256, message = "站点标语不能超过 256 个字符")
    private String tagline;

    /**
     * 单张图片上传体积上限（MB，范围 1-100）。
     */
    @Schema(description = "单张图片上传体积上限（MB，范围 1-100）", example = "10", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Min(value = 1, message = "图片上传上限最小为 1 MB")
    @Max(value = 100, message = "图片上传上限最大为 100 MB")
    private Integer uploadMaxImageMb;

    /**
     * 顶栏自定义外链列表。
     */
    @Schema(description = "顶栏自定义外链列表", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private List<SiteNavLinkVO> navLinks;

    /**
     * 是否启用顶栏专题自定义展示与排序；传 {@code false} 时恢复自动跟随目录树，传 {@code null} 时保持原配置不变。
     */
    @Schema(description = "是否启用顶栏专题自定义展示与排序（false 恢复自动跟随目录树，null 保持原配置不变）", example = "true", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private Boolean useCustomNavSections;

    /**
     * 自定义顶栏展示与排序的一级专题节点 ID 列表（仅当启用自定义时生效）。
     */
    @Schema(description = "自定义顶栏展示与排序的一级专题节点 ID 列表（仅当启用自定义时生效）", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private List<String> navSectionIds;

    /**
     * 兼容不包含顶栏外链与自定义专题列表的简化构造器。
     *
     * @param title            站点名称
     * @param tagline          站点标语
     * @param uploadMaxImageMb 单张图片上传上限（MB）
     */
    public UpdateSiteSettingsRequest(String title, String tagline, Integer uploadMaxImageMb) {
        this(title, tagline, uploadMaxImageMb, null, null, null);
    }

    /**
     * 兼容仅包含顶栏外链列表的构造器。
     *
     * @param title            站点名称
     * @param tagline          站点标语
     * @param uploadMaxImageMb 单张图片上传上限（MB）
     * @param navLinks         顶栏自定义外链列表
     */
    public UpdateSiteSettingsRequest(
            String title,
            String tagline,
            Integer uploadMaxImageMb,
            List<SiteNavLinkVO> navLinks
    ) {
        this(title, tagline, uploadMaxImageMb, navLinks, null, null);
    }
}
