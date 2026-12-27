package com.zhige.config;

import cn.hutool.core.util.StrUtil;
import com.zhige.security.AuthInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;
import java.nio.file.Paths;

@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final ZhigeProperties zhigeProperties;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor).addPathPatterns("/api/**");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String provider = StrUtil.blankToDefault(zhigeProperties.getStorage().getProvider(), "local");
        if ("local".equalsIgnoreCase(provider.trim())) {
            Path rootDir = Paths.get(zhigeProperties.getStorage().getLocal().getRootDir())
                    .toAbsolutePath()
                    .normalize();
            String location = rootDir.toUri().toString();
            if (!location.endsWith("/")) {
                location = location + "/";
            }
            registry.addResourceHandler("/uploads/**")
                    .addResourceLocations(location);
        }
    }
}
