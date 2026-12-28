package com.zhige.config;

import com.zhige.security.AuthInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Spring MVC 拦截器配置类。
 * <p>
 * 为 {@code /api/**} 路径统一挂载身份鉴权、管理员权限校验与注解限流拦截器。
 * 文件访问已全面交由 {@code /api/files/{configId}/get/**} 动态路由至页面配置的存储客户端，不再依赖静态目录映射。
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;

    /**
     * 注册 API 鉴权与限流拦截器。
     *
     * @param registry Spring MVC 拦截器注册表
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor).addPathPatterns("/api/**");
    }
}
