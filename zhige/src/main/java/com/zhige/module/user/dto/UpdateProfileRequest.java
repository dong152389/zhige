package com.zhige.module.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 更新用户个人资料请求 DTO。
 */
@Schema(description = "更新用户个人资料请求参数")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateProfileRequest {

    /**
     * 用户展示昵称。
     */
    @Schema(description = "用户展示昵称（不超过 64 个字符）", example = "知阁站长", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "昵称不能为空")
    @Size(max = 64, message = "昵称长度不能超过64个字符")
    private String nickname;

    /**
     * 个人简介。
     */
    @Schema(description = "个人简介（不超过 256 个字符）", example = "记录技术沉淀与工程实践", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 256, message = "个人简介不能超过256个字符")
    private String bio;

    /**
     * 头像图片访问地址。
     */
    @Schema(description = "头像图片访问地址（不超过 512 个字符）", example = "https://example.com/avatar.png", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 512, message = "头像地址不能超过512个字符")
    private String avatarUrl;
}
