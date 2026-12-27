package com.zhige.module.auth.dto;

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
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginRequest {

    @NotBlank(message = "账号不能为空")
    @Size(max = 128, message = "账号长度不能超过128个字符")
    private String account;

    @NotBlank(message = "密码不能为空")
    @Size(max = 64, message = "密码长度不能超过64个字符")
    private String password;
}
