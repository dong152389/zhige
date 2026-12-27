package com.zhige.module.site.dto;

import com.zhige.module.site.vo.SiteNavLinkVO;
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
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateSiteSettingsRequest {

    @NotBlank(message = "站点名称不能为空")
    @Size(max = 64, message = "站点名称不能超过 64 个字符")
    private String title;

    @Size(max = 256, message = "站点标语不能超过 256 个字符")
    private String tagline;

    @Min(value = 1, message = "图片上传上限最小为 1 MB")
    @Max(value = 100, message = "图片上传上限最大为 100 MB")
    private Integer uploadMaxImageMb;

    private List<SiteNavLinkVO> navLinks;

    /**
     * 兼容不包含顶栏外链列表的简化构造器。
     *
     * @param title            站点名称
     * @param tagline          站点标语
     * @param uploadMaxImageMb 单张图片上传上限（MB）
     */
    public UpdateSiteSettingsRequest(String title, String tagline, Integer uploadMaxImageMb) {
        this(title, tagline, uploadMaxImageMb, null);
    }
}
