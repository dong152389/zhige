package com.zhige.module.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 首次登录后强制修改默认账号、邮箱与密码的请求 DTO。
 */
@Schema(description = "首次登录后修改默认账号、邮箱与密码的请求参数")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class InitialCredentialsRequest {

    /**
     * 当前默认登录密码。
     */
    @Schema(description = "当前默认登录密码", example = "InitPass12345", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "当前密码不能为空")
    private String currentPassword;

    /**
     * 新用户名（3-32 个字符，仅支持字母、数字、下划线和短横线）。
     */
    @Schema(description = "新用户名（3-32 个字符，仅支持字母、数字、下划线和短横线）", example = "zhige_owner", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "新用户名不能为空")
    @Size(min = 3, max = 32, message = "用户名长度需为 3-32 个字符")
    @Pattern(regexp = "^[a-zA-Z0-9_-]{3,32}$", message = "用户名仅支持字母、数字、下划线和短横线")
    private String username;

    /**
     * 新绑定邮箱地址。
     */
    @Schema(description = "新绑定邮箱地址", example = "owner@example.com", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "新邮箱不能为空")
    @Email(message = "邮箱格式不正确")
    @Size(max = 128, message = "邮箱长度不能超过 128 个字符")
    private String email;

    /**
     * 新登录密码（8-64 位）。
     */
    @Schema(description = "新登录密码（长度需为 8-64 位）", example = "NewStrongPass123", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "新密码不能为空")
    @Size(min = 8, max = 64, message = "新密码长度需为 8-64 位")
    private String newPassword;
}
