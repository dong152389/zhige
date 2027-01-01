package com.zhige.module.ai.service;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.ai.dto.AiSettingsDTO;
import com.zhige.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RRateLimiter;
import org.redisson.api.RedissonClient;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AI 提问分钟级/日级独立限流与管理员豁免逻辑单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AiRateLimitServiceTest {

    @Mock
    private RedissonClient redissonClient;
    @Mock
    private AiSettingsService aiSettingsService;
    @Mock
    private RRateLimiter rateLimiter;
    @Mock
    private RAtomicLong atomicLong;

    private AiRateLimitService rateLimitService;

    /**
     * 初始化限流服务实例。
     */
    @BeforeEach
    void setUp() {
        rateLimitService = new AiRateLimitService(redissonClient, aiSettingsService);
    }

    /**
     * 验证管理员在开启豁免策略时跳过分钟级和日级 Redis 限流校验。
     */
    @Test
    void adminExemptWhenConfigured() {
        when(aiSettingsService.getSettings()).thenReturn(AiSettingsDTO.builder()
                .userRateLimitPerMinute(5)
                .userRateLimitPerDay(20)
                .adminExemptRateLimit(true)
                .build());

        UserPrincipal admin = new UserPrincipal(1L, "admin", "ADMIN");
        assertThatCode(() -> rateLimitService.checkAndConsume(admin)).doesNotThrowAnyException();
        verify(redissonClient, never()).getRateLimiter(anyString());
        verify(redissonClient, never()).getAtomicLong(anyString());
    }

    /**
     * 验证普通用户在未超限时正常放行。
     */
    @Test
    void regularUserAllowedWithinLimits() {
        when(aiSettingsService.getSettings()).thenReturn(AiSettingsDTO.builder()
                .userRateLimitPerMinute(10)
                .userRateLimitPerDay(100)
                .adminExemptRateLimit(true)
                .build());
        when(redissonClient.getRateLimiter(anyString())).thenReturn(rateLimiter);
        when(rateLimiter.tryAcquire(1)).thenReturn(true);
        when(redissonClient.getAtomicLong(anyString())).thenReturn(atomicLong);
        when(atomicLong.incrementAndGet()).thenReturn(1L);

        UserPrincipal user = new UserPrincipal(20L, "alice", "USER");
        assertThatCode(() -> rateLimitService.checkAndConsume(user)).doesNotThrowAnyException();
    }

    /**
     * 验证普通用户超过每分钟频率限制时抛出限流异常。
     */
    @Test
    void regularUserBlockedWhenMinuteLimitExceeded() {
        when(aiSettingsService.getSettings()).thenReturn(AiSettingsDTO.builder()
                .userRateLimitPerMinute(2)
                .userRateLimitPerDay(100)
                .adminExemptRateLimit(true)
                .build());
        when(redissonClient.getRateLimiter(anyString())).thenReturn(rateLimiter);
        when(rateLimiter.tryAcquire(1)).thenReturn(false);

        UserPrincipal user = new UserPrincipal(21L, "bob", "USER");
        assertThatThrownBy(() -> rateLimitService.checkAndConsume(user))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode().getCode())
                .isEqualTo(ErrorCodeConstants.AI_RATE_LIMITED.getCode());
        verify(redissonClient, never()).getAtomicLong(anyString());
    }

    /**
     * 验证普通用户超过当日提问上限时抛出限流异常。
     */
    @Test
    void regularUserBlockedWhenDayLimitExceeded() {
        when(aiSettingsService.getSettings()).thenReturn(AiSettingsDTO.builder()
                .userRateLimitPerMinute(10)
                .userRateLimitPerDay(5)
                .adminExemptRateLimit(true)
                .build());
        when(redissonClient.getRateLimiter(anyString())).thenReturn(rateLimiter);
        when(rateLimiter.tryAcquire(1)).thenReturn(true);
        when(redissonClient.getAtomicLong(anyString())).thenReturn(atomicLong);
        when(atomicLong.incrementAndGet()).thenReturn(6L);

        UserPrincipal user = new UserPrincipal(22L, "carol", "USER");
        assertThatThrownBy(() -> rateLimitService.checkAndConsume(user))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode().getCode())
                .isEqualTo(ErrorCodeConstants.AI_RATE_LIMITED.getCode());
    }
}
