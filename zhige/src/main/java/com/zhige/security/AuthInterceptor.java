package com.zhige.security;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.security.annotation.RateLimit;
import com.zhige.security.annotation.RequireAdmin;
import com.zhige.security.annotation.RequireAuth;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.lang.annotation.Annotation;

@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtTokenService jwtTokenService;
    private final BanService banService;
    private final RateLimitService rateLimitService;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        UserContext.clear();
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }

        boolean requiresAdmin = hasAnnotation(handlerMethod, RequireAdmin.class);
        boolean requiresAuth = requiresAdmin || hasAnnotation(handlerMethod, RequireAuth.class);

        String bearerToken = extractBearerToken(request.getHeader(HttpHeaders.AUTHORIZATION));
        if (StrUtil.isNotBlank(bearerToken)) {
            UserPrincipal principal = parseOptionalPrincipal(bearerToken, requiresAuth);
            if (principal != null) {
                if (banService.isBanned(principal.userId())) {
                    throw new BizException(ErrorCode.FORBIDDEN, "账号已被封禁");
                }
                UserContext.set(principal);
            }
        }

        if (requiresAuth && UserContext.get() == null) {
            UserContext.clear();
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (requiresAdmin && !UserContext.get().isAdmin()) {
            UserContext.clear();
            throw new BizException(ErrorCode.FORBIDDEN, "需要管理员权限");
        }

        RateLimit rateLimit = AnnotatedElementUtils.findMergedAnnotation(handlerMethod.getMethod(), RateLimit.class);
        if (rateLimit != null) {
            String baseKey = StrUtil.isNotBlank(rateLimit.key())
                    ? rateLimit.key()
                    : request.getMethod() + ":" + request.getRequestURI();
            String clientIp = rateLimitService.resolveClientIp(request);
            try {
                rateLimitService.checkAndConsume(baseKey + ":" + clientIp, rateLimit.maxRequests(), rateLimit.windowSeconds());
            } catch (RuntimeException ex) {
                UserContext.clear();
                throw ex;
            }
        }

        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
    }

    private UserPrincipal parseOptionalPrincipal(String token, boolean requiresAuth) {
        try {
            return jwtTokenService.parseAccessToken(token);
        } catch (BizException ex) {
            if (requiresAuth) {
                throw ex;
            }
            return null;
        }
    }

    private String extractBearerToken(String authorizationHeader) {
        if (StrUtil.isBlank(authorizationHeader)) {
            return null;
        }
        if (authorizationHeader.length() <= BEARER_PREFIX.length()) {
            return null;
        }
        if (!StrUtil.startWithIgnoreCase(authorizationHeader, BEARER_PREFIX)) {
            return null;
        }
        String token = authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        return StrUtil.isBlank(token) ? null : token;
    }

    private boolean hasAnnotation(HandlerMethod handlerMethod, Class<? extends Annotation> annotationType) {
        return AnnotatedElementUtils.hasAnnotation(handlerMethod.getMethod(), annotationType)
                || AnnotatedElementUtils.hasAnnotation(handlerMethod.getBeanType(), annotationType);
    }
}
