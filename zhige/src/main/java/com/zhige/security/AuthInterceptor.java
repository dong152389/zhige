package com.zhige.security;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.security.annotation.AllowPendingCredentialsChange;
import com.zhige.security.annotation.RateLimit;
import com.zhige.security.annotation.RequireAdmin;
import com.zhige.security.annotation.RequireAuth;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.lang.annotation.Annotation;

/**
 * API 身份鉴权、管理员权限校验与注解限流拦截器。
 * <p>
 * 负责解析 Bearer 访问令牌并写入线程上下文 {@link UserContext}，校验 {@link RequireAuth}、
 * {@link RequireAdmin} 与 {@link RateLimit} 注解语义，并在请求结束后清理线程上下文。
 */
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtTokenService jwtTokenService;
    private final BanService banService;
    private final RateLimitService rateLimitService;

    /**
     * 在控制器方法执行前完成可选/强制鉴权、封禁检测、管理员校验及限流扣减。
     *
     * @param request  当前 HTTP 请求
     * @param response 当前 HTTP 响应
     * @param handler  目标处理器对象
     * @return 校验通过时返回 {@code true}
     * @throws BizException 当未登录、令牌无效、账号被封禁、权限不足或触发限流时抛出
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        UserContext.clear();
        if (request.getDispatcherType() == DispatcherType.ASYNC) {
            return true;
        }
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
                    throw new BizException(ErrorCodeConstants.ACCOUNT_BANNED);
                }
                UserContext.set(principal);
            }
        }

        if (requiresAuth && UserContext.get() == null) {
            UserContext.clear();
            throw new BizException(ErrorCodeConstants.UNAUTHORIZED);
        }
        if (requiresAdmin && !UserContext.get().isAdmin()) {
            UserContext.clear();
            throw new BizException(ErrorCodeConstants.ADMIN_PERMISSION_REQUIRED);
        }
        if (requiresAuth
                && UserContext.get().mustChangeCredentials()
                && !hasAnnotation(handlerMethod, AllowPendingCredentialsChange.class)) {
            UserContext.clear();
            throw new BizException(ErrorCodeConstants.CREDENTIALS_CHANGE_REQUIRED);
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

    /**
     * 在请求处理完成后清理线程局部用户上下文，避免线程复用导致信息串扰。
     *
     * @param request  当前 HTTP 请求
     * @param response 当前 HTTP 响应
     * @param handler  目标处理器对象
     * @param ex       请求处理过程中抛出的异常（若有）
     */
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
    }

    /**
     * 解析访问令牌；对公开接口容忍无效令牌并按匿名访客放行，对受保护接口直接抛出异常。
     *
     * @param token        Bearer 访问令牌字符串
     * @param requiresAuth 当前接口是否强制要求登录
     * @return 解析出的用户主体；公开接口令牌无效时返回 {@code null}
     * @throws BizException 当接口要求登录且令牌无效或过期时抛出
     */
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

    /**
     * 从 HTTP {@code Authorization} 请求头中提取 Bearer 令牌内容。
     *
     * @param authorizationHeader 请求头原始值
     * @return 去除前缀与空白后的令牌字符串；格式不匹配或为空时返回 {@code null}
     */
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

    /**
     * 判断目标处理器方法或其所属控制器类上是否标注了指定注解。
     *
     * @param handlerMethod  目标处理器方法
     * @param annotationType 待检查的注解类型
     * @return 若方法或类存在该注解则返回 {@code true}
     */
    private boolean hasAnnotation(HandlerMethod handlerMethod, Class<? extends Annotation> annotationType) {
        return AnnotatedElementUtils.hasAnnotation(handlerMethod.getMethod(), annotationType)
                || AnnotatedElementUtils.hasAnnotation(handlerMethod.getBeanType(), annotationType);
    }
}
