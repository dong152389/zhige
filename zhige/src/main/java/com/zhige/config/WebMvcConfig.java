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

/**
 * Spring MVC 拦截器与静态资源映射配置类。
 * <p>
 * 为 {@code /api/**} 挂载鉴权与限流拦截器，并在使用本地存储时将 {@code /uploads/**} 映射至本地上传目录。
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final ZhigeProperties zhigeProperties;

    /**
     * 注册 API 鉴权与限流拦截器。
     *
     * @param registry Spring MVC 拦截器注册表
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authInterceptor).addPathPatterns("/api/**");
    }

    /**
     * 在本地文件存储模式下配置上传资源的静态访问路径映射。
     *
     * @param registry Spring MVC 静态资源处理器注册表
     */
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
