package com.zhige.module.auth.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 注销登录请求 DTO。
 * <p>
 * 可选携带当前客户端持有的刷新令牌，以便服务端主动吊销。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LogoutRequest {

    private String refreshToken;
}
