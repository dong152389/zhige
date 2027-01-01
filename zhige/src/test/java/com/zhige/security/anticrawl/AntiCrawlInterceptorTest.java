package com.zhige.security.anticrawl;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import com.zhige.security.RateLimitService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.DispatcherType;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 全站反爬虫高优先级拦截器单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AntiCrawlInterceptorTest {

    private static final String CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private RateLimitService rateLimitService;

    private ZhigeProperties properties;
    private AntiCrawlService antiCrawlService;
    private AntiCrawlInterceptor interceptor;

    @BeforeEach
    void setUp() {
        properties = new ZhigeProperties();
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        lenient().when(rateLimitService.resolveClientIp(any())).thenReturn("192.168.1.50");
        antiCrawlService = new AntiCrawlService(properties, redisTemplate, rateLimitService);
        interceptor = new AntiCrawlInterceptor(antiCrawlService);
    }

    /**
     * 验证 /api/health 健康探活接口豁免反爬虫拦截，同时依然注入防索引安全头。
     */
    @Test
    void healthEndpointBypassesAntiCrawlChecksButGetsSecurityHeaders() {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/health");
        req.addHeader("User-Agent", "curl/8.5.0");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(req, resp, new Object());

        assertThat(allowed).isTrue();
        assertThat(resp.getHeader("X-Robots-Tag")).contains("noindex");
        verify(rateLimitService, never()).checkAndConsume(anyString(), anyInt(), anyInt());
    }

    /**
     * 验证合法签名的文章正文请求可放行，且注入 no-store 防缓存头与文章级限流。
     */
    @Test
    void validSignedArticleRequestPassesAndSetsNoStoreHeaders() {
        when(redisTemplate.hasKey("anticrawl:ban:ip:192.168.1.50")).thenReturn(false);
        when(valueOperations.setIfAbsent(anyString(), eq("1"), any(Duration.class))).thenReturn(true);

        String ts = String.valueOf(System.currentTimeMillis());
        String nonce = "articleNonce1234567890ab";
        String fp = "v2|wd=0|lang=zh-CN";
        String sign = antiCrawlService.computeSignature("GET", "/api/notes/by-slug/intro", ts, nonce, fp,
                properties.getAntiCrawl().getSignSecret());

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/notes/by-slug/intro");
        req.addHeader("User-Agent", CHROME_UA);
        req.addHeader("Accept", "application/json");
        req.addHeader(AntiCrawlService.HEADER_TIMESTAMP, ts);
        req.addHeader(AntiCrawlService.HEADER_NONCE, nonce);
        req.addHeader(AntiCrawlService.HEADER_FINGERPRINT, fp);
        req.addHeader(AntiCrawlService.HEADER_SIGNATURE, sign);
        MockHttpServletResponse resp = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(req, resp, new Object());

        assertThat(allowed).isTrue();
        assertThat(resp.getHeader("Cache-Control")).contains("no-store");
        assertThat(resp.getHeader("X-Frame-Options")).isEqualTo("DENY");
        verify(rateLimitService).checkAndConsume("ac:article60s:192.168.1.50", 20, 60);
    }

    /**
     * 验证爬虫命中蜜罐接口时即使未带签名也会立即拉黑 IP 24 小时并拒绝访问。
     */
    @Test
    void honeypotPathImmediatelyBansClientIp() {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/notes/export");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        assertThatThrownBy(() -> interceptor.preHandle(req, resp, new Object()))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.ANTI_CRAWL_IP_BANNED);
        verify(valueOperations).set(eq("anticrawl:ban:ip:192.168.1.50"), anyString(), eq(Duration.ofHours(24)));
    }

    /**
     * 验证图片代理读取接口无需前端自定义签名头，但仍强制执行黑名单、UA 与防盗链校验。
     */
    @Test
    void fileProxyAllowsNormalImageTagRequestWithoutSignature() {
        when(redisTemplate.hasKey("anticrawl:ban:ip:192.168.1.50")).thenReturn(false);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/files/1/get/2026/12/20261229193000.png");
        req.setServerName("localhost");
        req.addHeader("User-Agent", CHROME_UA);
        req.addHeader("Referer", "http://localhost:5173/notes/intro");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(req, resp, new Object());

        assertThat(allowed).isTrue();
        assertThat(resp.getHeader("X-Robots-Tag")).contains("noimageindex");
    }

    /**
     * 验证 SSE 异步二次派发（DispatcherType.ASYNC）直接放行，避免重复校验 HMAC 防重放 Nonce。
     */
    @Test
    void asyncDispatchBypassesAntiCrawlReplayCheck() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/ai/chat/stream");
        req.setDispatcherType(DispatcherType.ASYNC);
        MockHttpServletResponse resp = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(req, resp, new Object());

        assertThat(allowed).isTrue();
        verify(rateLimitService, never()).checkAndConsume(anyString(), anyInt(), anyInt());
    }
}
