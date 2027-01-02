package com.zhige.module.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 刷新访问令牌请求 DTO。
 */
@Schema(description = "刷新访问令牌请求参数")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RefreshRequest {

    /**
     * 当前持有的刷新令牌。
     */
    @Schema(description = "当前持有的刷新令牌", example = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "refreshToken 不能为空")
    private String refreshToken;
}
