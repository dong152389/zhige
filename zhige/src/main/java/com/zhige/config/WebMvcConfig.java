package com.zhige.config;

import com.zhige.security.AuthInterceptor;
import com.zhige.security.anticrawl.AntiCrawlInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Spring MVC 拦截器配置类。
 * <p>
 * 为 {@code /api/**} 路径按顺序挂载反爬虫风控拦截器（最高优先级）以及身份鉴权、管理员权限校验与注解限流拦截器。
 * 文件访问已全面交由 {@code /api/files/{configId}/get/**} 动态路由至页面配置的存储客户端，不再依赖静态目录映射。
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final AntiCrawlInterceptor antiCrawlInterceptor;
    private final AuthInterceptor authInterceptor;

    /**
     * 注册反爬虫与 API 鉴权限流拦截器，确保反爬虫拦截器先于鉴权执行。
     *
     * @param registry Spring MVC 拦截器注册表
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(antiCrawlInterceptor)
                .addPathPatterns("/api/**")
                .order(0);
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/api/**")
                .order(10);
    }
}
