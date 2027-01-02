package com.zhige.module.auth.controller;

import com.zhige.common.api.Result;
import com.zhige.module.auth.dto.LoginRequest;
import com.zhige.module.auth.dto.LogoutRequest;
import com.zhige.module.auth.dto.RefreshRequest;
import com.zhige.module.auth.service.AuthService;
import com.zhige.module.auth.vo.AuthTokenVO;
import com.zhige.security.RateLimitService;
import com.zhige.security.annotation.AllowPendingCredentialsChange;
import com.zhige.security.annotation.RateLimit;
import com.zhige.security.annotation.RequireAuth;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证授权接口控制器。
 * <p>
 * 提供站长账号登录、访问令牌续期以及注销登录接口。
 */
@Tag(name = "认证授权", description = "站长登录、令牌续期与注销接口")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final RateLimitService rateLimitService;

    /**
     * 执行账号密码登录并签发双令牌凭证。
     *
     * @param request     登录请求参数
     * @param httpRequest 当前 HTTP 请求，用于解析客户端 IP 进行限流
     * @return 包含访问令牌、刷新令牌及用户信息的响应
     */
    @Operation(summary = "账号密码登录")
    @RateLimit(key = "auth:login", maxRequests = 20, windowSeconds = 60)
    @PostMapping("/login")
    public Result<AuthTokenVO> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return Result.ok(authService.login(request, rateLimitService.resolveClientIp(httpRequest)));
    }

    /**
     * 使用有效的刷新令牌轮换并重新签发双令牌凭证。
     *
     * @param request 刷新令牌请求参数
     * @return 新签发的双令牌及用户基础信息响应
     */
    @Operation(summary = "刷新访问令牌")
    @PostMapping("/refresh")
    public Result<AuthTokenVO> refresh(@Valid @RequestBody RefreshRequest request) {
        return Result.ok(authService.refresh(request));
    }

    /**
     * 注销当前登录会话并吊销传入的刷新令牌。
     *
     * @param request 可选的注销请求参数，携带待吊销的刷新令牌
     * @return 空成功响应
     */
    @Operation(summary = "注销当前会话")
    @RequireAuth
    @AllowPendingCredentialsChange
    @PostMapping("/logout")
    public Result<Void> logout(@RequestBody(required = false) LogoutRequest request) {
        authService.logout(request);
        return Result.ok();
    }
}
