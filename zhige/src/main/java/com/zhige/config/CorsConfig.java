package com.zhige.config;

import cn.hutool.core.collection.CollUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

@Configuration
@RequiredArgsConstructor
public class CorsConfig implements WebMvcConfigurer {

    private final ZhigeProperties zhigeProperties;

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
