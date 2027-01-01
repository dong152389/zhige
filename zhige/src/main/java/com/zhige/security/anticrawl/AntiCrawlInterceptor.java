package com.zhige.security.anticrawl;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 全站高优先级反爬虫与安全响应头拦截器。
 * <p>
 * 在 {@code AuthInterceptor} 之前执行，统一拦截 {@code /api/**} 请求：
 * 1) 注入全站防索引与安全响应头（{@code X-Robots-Tag}、{@code X-Frame-Options} 等）；
 * 2) 优先触发蜜罐路径即刻封禁；
 * 3) 执行 IP 黑名单、爬虫/无头浏览器指纹、HMAC-SHA256 防重放签名、分页越界与多维频率风控校验；
 * 4) 豁免 {@code OPTIONS} 预检与 {@code /api/health} 探活接口，对图片代理接口执行防盗链与 UA 限流保护。
 */
@Component
@RequiredArgsConstructor
public class AntiCrawlInterceptor implements HandlerInterceptor {

    private static final String HEALTH_PATH = "/api/health";
    private static final String FILE_PROXY_PREFIX = "/api/files/";
    private static final String FILE_PROXY_SEGMENT = "/get/";

    private final AntiCrawlService antiCrawlService;

    /**
     * 在控制器与鉴权拦截器执行前完成反爬虫风控校验与防抓取响应头注入。
     *
     * @param request  当前 HTTP 请求
     * @param response 当前 HTTP 响应
     * @param handler  目标处理器对象
     * @return 校验通过返回 {@code true}
     */
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (request.getDispatcherType() == DispatcherType.ASYNC) {
            return true;
        }
        applyAntiCrawlResponseHeaders(request, response);

        if (!antiCrawlService.isEnabled()) {
            return true;
        }
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }

        String uri = antiCrawlService.normalizePath(request.getRequestURI());
        if (HEALTH_PATH.equals(uri)) {
            return true;
        }

        String clientIp = antiCrawlService.resolveClientIp(request);
        if (antiCrawlService.isWhitelisted(clientIp)) {
            return true;
        }

        // 1. 蜜罐诱捕优先触发：无论是否带签名，命中即刻拉黑 24 小时
        if (antiCrawlService.isHoneypotPath(uri)) {
            antiCrawlService.handleHoneypotHit(clientIp, uri);
        }

        // 2. IP 黑名单校验
        antiCrawlService.verifyIpNotBanned(clientIp);

        boolean isFileProxy = isFileProxyRequest(request.getMethod(), uri);

        // 3. UA、浏览器特征头与自动化指纹校验
        antiCrawlService.verifyUserAgentAndBrowserSignals(request, clientIp, isFileProxy);

        // 4. 图片代理接口启用防盗链，普通 JSON/表单 API 强制校验动态签名与防重放 Nonce
        if (isFileProxy) {
            antiCrawlService.verifyFileHotlinkReferer(request, clientIp);
        } else {
            antiCrawlService.verifyRequestSignature(request, clientIp);
            antiCrawlService.verifyPaginationBounds(request, clientIp);
        }

        // 5. 多维频率风控校验
        antiCrawlService.verifyRateLimits(uri, clientIp);
        return true;
    }

    /**
     * 统一注入防搜索引擎/AI 索引与防点击劫持响应头，并对文章正文/草稿接口禁止中间代理缓存。
     *
     * @param request  当前 HTTP 请求
     * @param response 当前 HTTP 响应
     */
    private void applyAntiCrawlResponseHeaders(HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("X-Robots-Tag", "noindex, nofollow, noarchive, nosnippet, noimageindex");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Referrer-Policy", "same-origin");

        String uri = antiCrawlService.normalizePath(request.getRequestURI());
        if (uri.startsWith("/api/notes/by-slug/") || uri.endsWith("/draft") || uri.contains("/versions")) {
            response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate, private");
            response.setHeader("Pragma", "no-cache");
        }
    }

    /**
     * 判断请求是否为浏览器 {@code <img>} 标签发起的动态文件代理读取请求。
     *
     * @param method HTTP 请求方法
     * @param uri    规范化后的请求路径
     * @return 属于公开图片代理读取请求返回 {@code true}
     */
    private boolean isFileProxyRequest(String method, String uri) {
        return HttpMethod.GET.matches(method)
                && uri.startsWith(FILE_PROXY_PREFIX)
                && uri.contains(FILE_PROXY_SEGMENT);
    }
}
