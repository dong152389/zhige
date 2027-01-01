package com.zhige.module.ai.service;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.ai.dto.AiSettingsDTO;
import com.zhige.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RRateLimiter;
import org.redisson.api.RateType;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * AI 提问独立限流服务。
 * <p>
 * 基于 Redisson 对普通用户执行分钟级令牌桶 + 自然日计数器双重限流，支持按系统策略为管理员豁免限流。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiRateLimitService {

    private static final String MINUTE_KEY_PREFIX = "ai:rl:min:";
    private static final String DAY_KEY_PREFIX = "ai:rl:day:";

    private final RedissonClient redissonClient;
    private final AiSettingsService aiSettingsService;

    /**
     * 校验并扣减当前用户的 AI 提问配额（分钟级与日级双重校验）。
     *
     * @param principal 当前已登录用户主体
     * @throws BizException 当普通用户超过每分钟或每日上限时抛出
     */
    public void checkAndConsume(UserPrincipal principal) {
        if (principal == null || principal.userId() == null) {
            throw new BizException(ErrorCodeConstants.UNAUTHORIZED);
        }
        AiSettingsDTO settings = aiSettingsService.getSettings();
        if (principal.isAdmin() && settings.isAdminExemptRateLimit()) {
            return;
        }

        long userId = principal.userId();
        checkMinuteLimit(userId, settings.getUserRateLimitPerMinute());
        checkDayLimit(userId, settings.getUserRateLimitPerDay());
    }

    /**
     * 校验并消费分钟级 Redisson 令牌桶配额。
     *
     * @param userId    用户 ID
     * @param maxPerMin 每分钟允许最大次数
     * @throws BizException 超出每分钟频率上限时抛出
     */
    private void checkMinuteLimit(long userId, int maxPerMin) {
        if (maxPerMin <= 0) {
            return;
        }
        String key = MINUTE_KEY_PREFIX + userId + ":" + maxPerMin;
        RRateLimiter limiter = redissonClient.getRateLimiter(key);
        limiter.trySetRate(RateType.OVERALL, maxPerMin, Duration.ofMinutes(1), Duration.ofMinutes(5));
        if (!limiter.tryAcquire(1)) {
            log.warn("AI 提问触发分钟级限流：userId={}, limit={}/min", userId, maxPerMin);
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_RATE_LIMITED,
                    "提问过于频繁（每分钟上限 " + maxPerMin + " 次），请稍后再试"));
        }
    }

    /**
     * 校验并递增自然日提问次数配额。
     *
     * @param userId    用户 ID
     * @param maxPerDay 每日允许最大次数
     * @throws BizException 超出当日提问上限时抛出
     */
    private void checkDayLimit(long userId, int maxPerDay) {
        if (maxPerDay <= 0) {
            return;
        }
        LocalDate today = LocalDate.now();
        String key = DAY_KEY_PREFIX + userId + ":" + today;
        RAtomicLong counter = redissonClient.getAtomicLong(key);
        long current = counter.incrementAndGet();
        if (current == 1L) {
            LocalDateTime endOfDay = today.atTime(LocalTime.MAX);
            Duration ttl = Duration.between(LocalDateTime.now(), endOfDay).plusMinutes(5);
            if (ttl.isNegative() || ttl.isZero()) {
                ttl = Duration.ofHours(24);
            }
            counter.expire(ttl);
        }
        if (current > maxPerDay) {
            log.warn("AI 提问触发日级限流：userId={}, current={}, limit={}/day", userId, current, maxPerDay);
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_RATE_LIMITED,
                    "今日 AI 提问次数已达上限（" + maxPerDay + " 次），请明日再试"));
        }
    }
}
