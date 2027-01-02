package com.zhige.module.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 注销登录请求 DTO。
 * <p>
 * 可选携带当前客户端持有的刷新令牌，以便服务端主动吊销。
 */
@Schema(description = "注销登录请求参数")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LogoutRequest {

    /**
     * 待服务端主动吊销的刷新令牌（可选）。
     */
    @Schema(description = "待服务端主动吊销的刷新令牌", example = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String refreshToken;
}
