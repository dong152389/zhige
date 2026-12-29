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

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 全站反爬虫风控核心服务单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AntiCrawlServiceTest {

    private static final String CHROME_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private RateLimitService rateLimitService;

    private ZhigeProperties properties;
    private AntiCrawlService service;

    @BeforeEach
    void setUp() {
        properties = new ZhigeProperties();
        properties.setCorsAllowedOrigins(List.of("http://localhost:5173", "https://notes.example.com"));
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        service = new AntiCrawlService(properties, redisTemplate, rateLimitService);
    }

    /**
     * 验证合法浏览器请求携带正确 HMAC-SHA256 签名与首次 Nonce 可顺利通过校验。
     */
    @Test
    void verifyRequestSignatureAllowsValidFreshSignedRequest() {
        when(valueOperations.setIfAbsent(eq("anticrawl:nonce:abcdef1234567890abcdef12"), eq("1"), any(Duration.class)))
                .thenReturn(true);

        String ts = String.valueOf(System.currentTimeMillis());
        String nonce = "abcdef1234567890abcdef12";
        String fp = "v2|wd=0|lang=zh-CN|tz=Asia/Shanghai|scr=1920x1080";
        String sign = service.computeSignature("GET", "/api/notes/by-slug/中文笔记", ts, nonce, fp,
                properties.getAntiCrawl().getSignSecret());

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/notes/by-slug/%E4%B8%AD%E6%96%87%E7%AC%94%E8%AE%B0");
        request.addHeader(AntiCrawlService.HEADER_TIMESTAMP, ts);
        request.addHeader(AntiCrawlService.HEADER_NONCE, nonce);
        request.addHeader(AntiCrawlService.HEADER_FINGERPRINT, fp);
        request.addHeader(AntiCrawlService.HEADER_SIGNATURE, sign);

        service.verifyRequestSignature(request, "10.0.0.1");
        verify(valueOperations).setIfAbsent(eq("anticrawl:nonce:" + nonce), eq("1"), any(Duration.class));
    }

    /**
     * 验证同一 Nonce 二次重放会被防重放机制拦截并返回 40310。
     */
    @Test
    void verifyRequestSignatureRejectsReplayedNonce() {
        when(valueOperations.setIfAbsent(eq("anticrawl:nonce:replayednonce1234567890"), eq("1"), any(Duration.class)))
                .thenReturn(false);
        when(valueOperations.increment(anyString())).thenReturn(1L);

        String ts = String.valueOf(System.currentTimeMillis());
        String nonce = "replayednonce1234567890";
        String fp = "v2|wd=0";
        String sign = service.computeSignature("GET", "/api/home", ts, nonce, fp,
                properties.getAntiCrawl().getSignSecret());

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/home");
        request.addHeader(AntiCrawlService.HEADER_TIMESTAMP, ts);
        request.addHeader(AntiCrawlService.HEADER_NONCE, nonce);
        request.addHeader(AntiCrawlService.HEADER_FINGERPRINT, fp);
        request.addHeader(AntiCrawlService.HEADER_SIGNATURE, sign);

        assertThatThrownBy(() -> service.verifyRequestSignature(request, "10.0.0.2"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.ANTI_CRAWL_REPLAY_DETECTED);
    }

    /**
     * 验证过期时间戳请求会被防重放窗口拦截。
     */
    @Test
    void verifyRequestSignatureRejectsExpiredTimestamp() {
        when(valueOperations.increment(anyString())).thenReturn(1L);

        String expiredTs = String.valueOf(System.currentTimeMillis() - 180_000L);
        String nonce = "validnonce12345678901234";
        String fp = "v2|wd=0";
        String sign = service.computeSignature("GET", "/api/home", expiredTs, nonce, fp,
                properties.getAntiCrawl().getSignSecret());

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/home");
        request.addHeader(AntiCrawlService.HEADER_TIMESTAMP, expiredTs);
        request.addHeader(AntiCrawlService.HEADER_NONCE, nonce);
        request.addHeader(AntiCrawlService.HEADER_FINGERPRINT, fp);
        request.addHeader(AntiCrawlService.HEADER_SIGNATURE, sign);

        assertThatThrownBy(() -> service.verifyRequestSignature(request, "10.0.0.3"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.ANTI_CRAWL_REPLAY_DETECTED);
    }

    /**
     * 验证被篡改签名或请求路径的伪造请求被立即拦截返回 40309。
     */
    @Test
    void verifyRequestSignatureRejectsTamperedSignature() {
        when(valueOperations.increment(anyString())).thenReturn(1L);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/home");
        request.addHeader(AntiCrawlService.HEADER_TIMESTAMP, String.valueOf(System.currentTimeMillis()));
        request.addHeader(AntiCrawlService.HEADER_NONCE, "tamperednonce12345678901");
        request.addHeader(AntiCrawlService.HEADER_FINGERPRINT, "v2|wd=0");
        request.addHeader(AntiCrawlService.HEADER_SIGNATURE, "0000000000000000000000000000000000000000000000000000000000000000");

        assertThatThrownBy(() -> service.verifyRequestSignature(request, "10.0.0.4"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.ANTI_CRAWL_SIGNATURE_INVALID);
    }

    /**
     * 验证空 UA、常见爬虫/脚本 UA（Python/Scrapy/GPTBot/HeadlessChrome）以及前端自动化标记 wd=1 均被拦截。
     */
    @Test
    void verifyUserAgentAndBrowserSignalsBlocksBotsAndAutomation() {
        when(valueOperations.increment(anyString())).thenReturn(1L);

        for (String badUa : List.of("", "python-requests/2.32.3", "Scrapy/2.11.0", "GPTBot/1.0", "Mozilla/5.0 HeadlessChrome/130")) {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/home");
            if (!badUa.isEmpty()) {
                req.addHeader("User-Agent", badUa);
            }
            req.addHeader("Accept", "application/json");
            assertThatThrownBy(() -> service.verifyUserAgentAndBrowserSignals(req, "10.0.0.5", false))
                    .isInstanceOf(BizException.class)
                    .extracting(ex -> ((BizException) ex).getErrorCode())
                    .isEqualTo(ErrorCodeConstants.ANTI_CRAWL_BLOCKED);
        }

        MockHttpServletRequest automatedReq = new MockHttpServletRequest("GET", "/api/home");
        automatedReq.addHeader("User-Agent", CHROME_UA);
        automatedReq.addHeader("Accept", "application/json");
        automatedReq.addHeader(AntiCrawlService.HEADER_FINGERPRINT, "v2|wd=1|lang=zh-CN");

        assertThatThrownBy(() -> service.verifyUserAgentAndBrowserSignals(automatedReq, "10.0.0.6", false))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.ANTI_CRAWL_BLOCKED);
    }

    /**
     * 验证违规累计达到阈值后自动写入 Redis IP 封禁黑名单，且踩中蜜罐时立即封禁 24 小时。
     */
    @Test
    void recordStrikeAutoBansAtThresholdAndHoneypotBansImmediately() {
        properties.getAntiCrawl().setStrikeThreshold(3);
        when(valueOperations.increment("anticrawl:strike:ip:10.0.0.7")).thenReturn(3L);
        when(valueOperations.increment("anticrawl:ban-count:ip:10.0.0.7")).thenReturn(1L);

        service.recordStrike("10.0.0.7", "恶意爬虫探测");
        verify(valueOperations).set(eq("anticrawl:ban:ip:10.0.0.7"), anyString(), eq(Duration.ofMinutes(60)));

        assertThatThrownBy(() -> service.handleHoneypotHit("10.0.0.8", "/api/notes/export"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.ANTI_CRAWL_IP_BANNED);
        verify(valueOperations).set(eq("anticrawl:ban:ip:10.0.0.8"), anyString(), eq(Duration.ofHours(24)));
    }

    /**
     * 验证深分页与超大单页条数参数越界被拦截，防止批量拖库遍历。
     */
    @Test
    void verifyPaginationBoundsRejectsExcessivePageOrSize() {
        when(valueOperations.increment(anyString())).thenReturn(1L);

        MockHttpServletRequest deepPageReq = new MockHttpServletRequest("GET", "/api/home/articles");
        deepPageReq.setParameter("page", "51");
        assertThatThrownBy(() -> service.verifyPaginationBounds(deepPageReq, "10.0.0.9"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.ANTI_CRAWL_BLOCKED);

        MockHttpServletRequest hugeSizeReq = new MockHttpServletRequest("GET", "/api/search");
        hugeSizeReq.setParameter("size", "500");
        assertThatThrownBy(() -> service.verifyPaginationBounds(hugeSizeReq, "10.0.0.9"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.ANTI_CRAWL_BLOCKED);
    }

    /**
     * 验证动态文件代理接口拒绝外部第三方 Referer 盗链，放行同源与允许跨域来源。
     */
    @Test
    void verifyFileHotlinkRefererBlocksThirdPartyAndAllowsSameOrigin() {
        when(valueOperations.increment(anyString())).thenReturn(1L);

        MockHttpServletRequest allowedReq = new MockHttpServletRequest("GET", "/api/files/1/get/2026/12/a.png");
        allowedReq.setServerName("notes.example.com");
        allowedReq.addHeader("Referer", "https://notes.example.com/notes/hello");
        service.verifyFileHotlinkReferer(allowedReq, "10.0.0.10");

        MockHttpServletRequest stolenReq = new MockHttpServletRequest("GET", "/api/files/1/get/2026/12/a.png");
        stolenReq.setServerName("notes.example.com");
        stolenReq.addHeader("Referer", "https://evil-scraper.org/mirror");
        assertThatThrownBy(() -> service.verifyFileHotlinkReferer(stolenReq, "10.0.0.10"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.ANTI_CRAWL_BLOCKED);
    }

    /**
     * 验证固定测试向量下服务端 HMAC-SHA256 签名输出稳定，便于与前端纯 TS 实现逐字节交叉核验。
     */
    @Test
    void computeSignatureMatchesStandardHmacSha256Vector() {
        String sig = service.computeSignature(
                "GET",
                "/api/home",
                "1798544700000",
                "0123456789abcdef01234567",
                "v2|wd=0|lang=zh-CN",
                "zhige-ac-v2-default-sign-salt-2026"
        );
        assertThat(sig).isEqualTo("0f8b6f2bdda6d47e4ba6d5cf8a93c6684664dd068aeb46499add76da8eb62fb7");
    }
}
