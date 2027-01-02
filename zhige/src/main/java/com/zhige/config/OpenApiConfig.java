package com.zhige.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * OpenAPI 3 与 Knife4j 接口文档配置类。
 * <p>
 * 定义全站文档基础元信息、全局 Bearer JWT 鉴权方案与模块化接口分组。
 * 鉴于 Knife4j 5.0.0 的 Boot 4 Starter 为纯依赖聚合包（不包含后端拦截过滤器），
 * 本配置类同时在生产屏蔽模式或关闭文档开关时注册静态入口拦截过滤器，防止 {@code /doc.html} 等静态资源暴露。
 */
@Slf4j
@Configuration
public class OpenApiConfig {

    /**
     * 全局 Bearer JWT 鉴权方案名称。
     */
    public static final String SECURITY_SCHEME_NAME = "Authorization";

    /**
     * 构建全站 OpenAPI 3 核心描述对象，注册文档元信息与全局 HTTP Bearer JWT 鉴权方案。
     *
     * @return 配置完成的 {@link OpenAPI} 实例
     */
    @Bean
    public OpenAPI zhigeOpenAPI() {
        String description = """
                知阁（ZhiGe）V2 单站个人笔记与技术博客系统 REST API 文档。
                
                调试说明：
                1. 调用登录接口（POST /api/auth/login）获取 `accessToken` 后，请在文档右上角或全局认证中配置 Bearer 令牌；
                2. 若本地调试开启了反爬虫动态签名校验，可在 `application-local.yml` 中关闭 `zhige.anti-crawl.signature-required`，或将本机 IP 加入 `zhige.anti-crawl.whitelisted-ips`。
                """;

        SecurityScheme bearerScheme = new SecurityScheme()
                .name(SECURITY_SCHEME_NAME)
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer")
                .bearerFormat("JWT")
                .description("请输入登录后获取的 JWT 访问令牌（无需手动拼接 `Bearer ` 前缀）");

        return new OpenAPI()
                .info(new Info()
                        .title("知阁（ZhiGe）REST API 文档")
                        .version("v2.0")
                        .description(description))
                .components(new Components().addSecuritySchemes(SECURITY_SCHEME_NAME, bearerScheme))
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME_NAME));
    }

    /**
     * 注册「01-全站接口」分组，覆盖 {@code com.zhige.module} 下所有 {@code /api/**} 业务接口。
     *
     * @return 全站接口分组配置
     */
    @Bean
    public GroupedOpenApi allApiGroup() {
        return GroupedOpenApi.builder()
                .group("all")
                .displayName("01-全站接口")
                .packagesToScan("com.zhige.module")
                .pathsToMatch("/api/**")
                .build();
    }

    /**
     * 注册「02-认证与站点」分组，覆盖认证授权、用户资料、站点配置与系统探活模块。
     *
     * @return 认证与站点分组配置
     */
    @Bean
    public GroupedOpenApi authSiteApiGroup() {
        return GroupedOpenApi.builder()
                .group("auth-site")
                .displayName("02-认证与站点")
                .packagesToScan(
                        "com.zhige.module.auth",
                        "com.zhige.module.user",
                        "com.zhige.module.site",
                        "com.zhige.module.system"
                )
                .build();
    }

    /**
     * 注册「03-文档与检索」分组，覆盖文档管理、全文检索、阅读进度与回收站模块。
     *
     * @return 文档与检索分组配置
     */
    @Bean
    public GroupedOpenApi docSearchApiGroup() {
        return GroupedOpenApi.builder()
                .group("doc-search")
                .displayName("03-文档与检索")
                .packagesToScan(
                        "com.zhige.module.doc",
                        "com.zhige.module.search",
                        "com.zhige.module.progress",
                        "com.zhige.module.recycle"
                )
                .build();
    }

    /**
     * 注册「04-文件与存储」分组，覆盖图片上传、动态文件代理读取与存储方案配置模块。
     *
     * @return 文件与存储分组配置
     */
    @Bean
    public GroupedOpenApi fileApiGroup() {
        return GroupedOpenApi.builder()
                .group("file")
                .displayName("04-文件与存储")
                .packagesToScan("com.zhige.module.file")
                .build();
    }

    /**
     * 注册「05-AI 知识库」分组，覆盖门户端 AI 问答与管理后台 AI 配置/索引/用量模块。
     *
     * @return AI 知识库分组配置
     */
    @Bean
    public GroupedOpenApi aiApiGroup() {
        return GroupedOpenApi.builder()
                .group("ai")
                .displayName("05-AI 知识库")
                .packagesToScan("com.zhige.module.ai")
                .build();
    }

    /**
     * 在生产屏蔽模式或文档开关关闭时注册高优先级拦截过滤器，屏蔽 Knife4j 静态入口与 OpenAPI 端点。
     * <p>
     * 说明：Knife4j 5.0.0 的 Boot 4 Starter 不再内置后端拦截器，因此当 {@code knife4j.production=true}
     * 或关闭 {@code knife4j.enable} / {@code springdoc.api-docs.enabled} 时，由本过滤器主动返回 404。
     *
     * @return 接口文档入口屏蔽过滤器注册对象
     */
    @Bean
    @ConditionalOnExpression("'${knife4j.production:false}'.equalsIgnoreCase('true') "
            + "|| '${knife4j.enable:true}'.equalsIgnoreCase('false') "
            + "|| '${springdoc.api-docs.enabled:true}'.equalsIgnoreCase('false')")
    public FilterRegistrationBean<ApiDocsGuardFilter> apiDocsGuardFilterRegistration() {
        log.info("接口文档已处于屏蔽状态，正在注册静态入口拦截过滤器以保护文档端点");
        FilterRegistrationBean<ApiDocsGuardFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(new ApiDocsGuardFilter());
        registration.addUrlPatterns("/doc.html", "/webjars/knife4j/*", "/v3/api-docs", "/v3/api-docs/*",
                "/swagger-ui.html", "/swagger-ui/*");
        registration.setName("apiDocsGuardFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    /**
     * 接口文档生产屏蔽过滤器，统一对文档页面、静态资源与描述 JSON 响应 HTTP 404。
     */
    static final class ApiDocsGuardFilter extends OncePerRequestFilter {

        /**
         * 拦截命中的文档路径并返回 HTTP 404，防止生产环境泄露接口结构与静态文档页。
         *
         * @param request     当前 HTTP 请求
         * @param response    当前 HTTP 响应
         * @param filterChain 过滤器链
         * @throws ServletException Servlet 处理异常
         * @throws IOException      IO 异常
         */
        @Override
        protected void doFilterInternal(
                HttpServletRequest request,
                HttpServletResponse response,
                FilterChain filterChain
        ) throws ServletException, IOException {
            log.debug("已屏蔽对接口文档资源的访问：uri={}", request.getRequestURI());
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
        }
    }
}
