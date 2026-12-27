package com.zhige.security;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RRateLimiter;
import org.redisson.api.RateType;
import org.redisson.api.RedissonClient;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link RateLimitService} 单元测试。
 * <p>
 * 覆盖 Redisson {@link RRateLimiter} 令牌初始化与获取、超限抛错、非法参数跳过以及客户端 IP 解析逻辑。
 */
@ExtendWith(MockitoExtension.class)
class RateLimitServiceTest {

    /**
     * 模拟的 Redisson 客户端。
     */
    @Mock
    private RedissonClient redissonClient;

    /**
     * 模拟的分布式限流器。
     */
    @Mock
    private RRateLimiter rateLimiter;

    /**
     * 被测限流服务实例。
     */
    private RateLimitService rateLimitService;

    /**
     * 在每个测试执行前初始化被测服务实例。
     */
    @BeforeEach
    void setUp() {
        rateLimitService = new RateLimitService(redissonClient);
    }

    /**
     * 验证正常请求会按拼接参数后的完整键获取限流器、设置最小 60 秒保活时长并消费 1 个令牌。
     */
    @Test
    void checkAndConsumeInitializesLimiterWithMinimumKeepAliveAndPassesWhenAcquired() {
        String expectedKey = "rl:auth:login:ip:127.0.0.1:20:10";
        when(redissonClient.getRateLimiter(expectedKey)).thenReturn(rateLimiter);
        when(rateLimiter.tryAcquire(1)).thenReturn(true);

        assertThatCode(() -> rateLimitService.checkAndConsume("auth:login:ip:127.0.0.1", 20, 10))
                .doesNotThrowAnyException();

        verify(redissonClient).getRateLimiter(expectedKey);
        verify(rateLimiter).trySetRate(RateType.OVERALL, 20, Duration.ofSeconds(10), Duration.ofSeconds(60));
        verify(rateLimiter).tryAcquire(1);
    }

    /**
     * 验证窗口时长大于 30 秒时，保活时长按两倍时间窗口计算并在获取令牌成功时正常放行。
     */
    @Test
    void checkAndConsumeUsesDoubleWindowAsKeepAliveWhenWindowExceedsThirtySeconds() {
        String expectedKey = "rl:api:search:10.0.0.1:30:60";
        when(redissonClient.getRateLimiter(expectedKey)).thenReturn(rateLimiter);
        when(rateLimiter.tryAcquire(1)).thenReturn(true);

        assertThatCode(() -> rateLimitService.checkAndConsume("api:search:10.0.0.1", 30, 60))
                .doesNotThrowAnyException();

        verify(redissonClient).getRateLimiter(expectedKey);
        verify(rateLimiter).trySetRate(RateType.OVERALL, 30, Duration.ofSeconds(60), Duration.ofSeconds(120));
        verify(rateLimiter).tryAcquire(1);
    }

    /**
     * 验证当 {@link RRateLimiter#tryAcquire(long)} 返回 {@code false} 时抛出 {@link ErrorCodeConstants#TOO_MANY_REQUESTS}。
     */
    @Test
    void checkAndConsumeThrowsTooManyRequestsWhenAcquireRejected() {
        String expectedKey = "rl:auth:login:account:admin:10:60";
        when(redissonClient.getRateLimiter(expectedKey)).thenReturn(rateLimiter);
        when(rateLimiter.tryAcquire(1)).thenReturn(false);

        assertThatThrownBy(() -> rateLimitService.checkAndConsume("auth:login:account:admin", 10, 60))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.TOO_MANY_REQUESTS);

        verify(redissonClient).getRateLimiter(expectedKey);
        verify(rateLimiter).trySetRate(RateType.OVERALL, 10, Duration.ofSeconds(60), Duration.ofSeconds(120));
        verify(rateLimiter).tryAcquire(1);
    }

    /**
     * 验证空键名或非正数配额与窗口参数直接返回，且不访问 Redisson 客户端。
     */
    @Test
    void checkAndConsumeSkipsWhenKeyBlankOrParametersNonPositive() {
        rateLimitService.checkAndConsume(null, 10, 60);
        rateLimitService.checkAndConsume("", 10, 60);
        rateLimitService.checkAndConsume("   ", 10, 60);
        rateLimitService.checkAndConsume("valid:key", 0, 60);
        rateLimitService.checkAndConsume("valid:key", -5, 60);
        rateLimitService.checkAndConsume("valid:key", 10, 0);
        rateLimitService.checkAndConsume("valid:key", 10, -10);

        verifyNoInteractions(redissonClient);
    }

    /**
     * 验证存在多个代理 IP 的 {@code X-Forwarded-For} 请求头时优先取首个去空格后的客户端 IP。
     */
    @Test
    void resolveClientIpExtractsFirstAddressFromForwardedForHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", " 203.0.113.10 , 10.0.0.1, 10.0.0.2 ");
        request.addHeader("X-Real-IP", "198.51.100.5");
        request.setRemoteAddr("127.0.0.1");

        assertThat(rateLimitService.resolveClientIp(request)).isEqualTo("203.0.113.10");
    }

    /**
     * 验证缺少有效 {@code X-Forwarded-For} 时回退到去空格后的 {@code X-Real-IP}。
     */
    @Test
    void resolveClientIpFallsBackToRealIpHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Forwarded-For", "   ");
        request.addHeader("X-Real-IP", " 198.51.100.5 ");
        request.setRemoteAddr("127.0.0.1");

        assertThat(rateLimitService.resolveClientIp(request)).isEqualTo("198.51.100.5");
    }

    /**
     * 验证缺少代理请求头时回退到 {@code remoteAddr}，请求对象为空或无地址时返回 {@code unknown}。
     */
    @Test
    void resolveClientIpFallsBackToRemoteAddrAndUnknown() {
        MockHttpServletRequest requestWithAddr = new MockHttpServletRequest();
        requestWithAddr.setRemoteAddr("192.168.1.25");
        assertThat(rateLimitService.resolveClientIp(requestWithAddr)).isEqualTo("192.168.1.25");

        MockHttpServletRequest requestWithoutAddr = new MockHttpServletRequest();
        requestWithoutAddr.setRemoteAddr("");
        assertThat(rateLimitService.resolveClientIp(requestWithoutAddr)).isEqualTo("unknown");

        assertThat(rateLimitService.resolveClientIp(null)).isEqualTo("unknown");
    }
}
