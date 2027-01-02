package com.zhige.module.auth.vo;

import com.zhige.module.user.vo.UserProfileVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 登录或令牌续期成功后的认证凭证响应视图对象。
 */
@Schema(description = "认证凭证响应视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthTokenVO {

    /**
     * 短期访问令牌（Access Token）。
     */
    @Schema(description = "短期访问令牌（Access Token）", example = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...")
    private String accessToken;

    /**
     * 用于续期的刷新令牌（Refresh Token）。
     */
    @Schema(description = "用于续期的刷新令牌（Refresh Token）", example = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...")
    private String refreshToken;

    /**
     * 访问令牌有效期（秒）。
     */
    @Schema(description = "访问令牌有效期（秒）", example = "7200")
    private long expiresIn;

    /**
     * 当前登录用户的个人资料信息。
     */
    @Schema(description = "当前登录用户的个人资料信息")
    private UserProfileVO user;
}
