package com.zhige.module.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 账号登录请求 DTO。
 * <p>
 * 支持使用用户名或邮箱搭配密码完成身份认证。
 */
@Schema(description = "账号登录请求参数")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginRequest {

    /**
     * 登录账号（支持用户名或邮箱）。
     */
    @Schema(description = "登录账号（支持用户名或邮箱）", example = "admin", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "账号不能为空")
    @Size(max = 128, message = "账号长度不能超过128个字符")
    private String account;

    /**
     * 登录密码。
     */
    @Schema(description = "登录密码", example = "ExamplePass123", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "密码不能为空")
    @Size(max = 64, message = "密码长度不能超过64个字符")
    private String password;
}
