package com.zhige.config;

import cn.hutool.core.collection.CollUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * 跨域资源共享（CORS）配置类。
 * <p>
 * 根据 {@link ZhigeProperties#getCorsAllowedOrigins()} 为 {@code /api/**} 路径注册允许的来源、请求方法与响应头。
 */
@Configuration
@RequiredArgsConstructor
public class CorsConfig implements WebMvcConfigurer {

    private final ZhigeProperties zhigeProperties;

    /**
     * 注册全站 API 的跨域映射规则。
     *
     * @param registry Spring MVC 跨域注册表
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        List<String> origins = zhigeProperties.getCorsAllowedOrigins();
        String[] allowedOrigins = CollUtil.isEmpty(origins)
                ? new String[]{"http://localhost:5173"}
                : origins.toArray(String[]::new);

        registry.addMapping("/api/**")
                .allowedOriginPatterns(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
                .allowedHeaders("*")
                .exposedHeaders("X-Book-Access-Token")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
