package com.zhige.module.auth.controller;

import com.zhige.common.api.Result;
import com.zhige.module.auth.dto.LoginRequest;
import com.zhige.module.auth.dto.LogoutRequest;
import com.zhige.module.auth.dto.RefreshRequest;
import com.zhige.module.auth.dto.RegisterRequest;
import com.zhige.module.auth.dto.SendCodeRequest;
import com.zhige.module.auth.service.AuthService;
import com.zhige.module.auth.vo.AuthTokenVO;
import com.zhige.security.RateLimitService;
import com.zhige.security.annotation.RateLimit;
import com.zhige.security.annotation.RequireAuth;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final RateLimitService rateLimitService;

    @RateLimit(key = "auth:send-code", maxRequests = 15, windowSeconds = 60)
    @PostMapping("/send-code")
    public Result<Void> sendCode(@Valid @RequestBody SendCodeRequest request, HttpServletRequest httpRequest) {
        authService.sendCode(request, rateLimitService.resolveClientIp(httpRequest));
        return Result.ok();
    }

    @RateLimit(key = "auth:register", maxRequests = 10, windowSeconds = 60)
    @PostMapping("/register")
    public Result<AuthTokenVO> register(@Valid @RequestBody RegisterRequest request) {
        return Result.ok(authService.register(request));
    }

    @RateLimit(key = "auth:login", maxRequests = 20, windowSeconds = 60)
    @PostMapping("/login")
    public Result<AuthTokenVO> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return Result.ok(authService.login(request, rateLimitService.resolveClientIp(httpRequest)));
    }

    @PostMapping("/refresh")
    public Result<AuthTokenVO> refresh(@Valid @RequestBody RefreshRequest request) {
        return Result.ok(authService.refresh(request));
    }

    @RequireAuth
    @PostMapping("/logout")
    public Result<Void> logout(@RequestBody(required = false) LogoutRequest request) {
        authService.logout(request);
        return Result.ok();
    }
}
