package com.zhige.module.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 修改登录密码请求 DTO。
 */
@Schema(description = "修改登录密码请求参数")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChangePasswordRequest {

    /**
     * 当前登录原密码。
     */
    @Schema(description = "当前登录原密码", example = "OldPass12345", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "原密码不能为空")
    private String oldPassword;

    /**
     * 新登录密码（6-64 位）。
     */
    @Schema(description = "新登录密码（长度需为 6-64 位）", example = "NewPass12345", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "新密码不能为空")
    @Size(min = 6, max = 64, message = "新密码长度需为6-64位")
    private String newPassword;
}
