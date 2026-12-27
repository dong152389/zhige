package com.zhige.security;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RRateLimiter;
import org.redisson.api.RateType;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import java.time.Duration;

/**
 * 基于 Redisson {@link RRateLimiter} 的分布式限流服务。
 * <p>
 * 按限流桶键名及限流参数维度隔离 Redis 中的令牌桶状态，确保规则调整可立即生效，
 * 并通过 {@code keepAliveTime} 自动回收长期闲置的限流器键，避免内存持续膨胀。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RateLimitService {

    /**
     * 限流器在 Redis 中的统一键名前缀。
     */
    private static final String KEY_PREFIX = "rl:";

    /**
     * 限流器闲置回收的最小保留时长（单位：秒）。
     */
    private static final long MIN_KEEP_ALIVE_SECONDS = 60L;

    /**
     * Redisson 分布式客户端。
     */
    private final RedissonClient redissonClient;

    /**
     * 对指定限流桶初始化规则（若尚未存在）并尝试获取一个访问令牌。
     * <p>
     * 限流键拼接 {@code maxRequests} 与 {@code windowSeconds}，避免参数变更后复用旧的 Redis 配置。
     *
     * @param bucketKey     限流桶业务键名（不含 {@code rl:} 前缀）
     * @param maxRequests   单个时间窗口内允许的最大请求次数；小于等于 0 时跳过限流
     * @param windowSeconds 时间窗口长度（单位：秒）；小于等于 0 时跳过限流
     * @throws BizException 当窗口内可用令牌不足时抛出 {@link ErrorCodeConstants#TOO_MANY_REQUESTS}
     */
    public void checkAndConsume(String bucketKey, int maxRequests, int windowSeconds) {
        if (StrUtil.isBlank(bucketKey) || maxRequests <= 0 || windowSeconds <= 0) {
            return;
        }
        String fullKey = KEY_PREFIX + bucketKey + ":" + maxRequests + ":" + windowSeconds;
        RRateLimiter rateLimiter = redissonClient.getRateLimiter(fullKey);
        Duration interval = Duration.ofSeconds(windowSeconds);
        Duration keepAlive = Duration.ofSeconds(Math.max(windowSeconds * 2L, MIN_KEEP_ALIVE_SECONDS));
        rateLimiter.trySetRate(RateType.OVERALL, maxRequests, interval, keepAlive);
        boolean acquired = rateLimiter.tryAcquire(1);
        if (!acquired) {
            log.warn("接口请求触发限流：bucketKey={}, maxRequests={}, windowSeconds={}", bucketKey, maxRequests, windowSeconds);
            throw new BizException(ErrorCodeConstants.TOO_MANY_REQUESTS);
        }
    }

    /**
     * 解析请求来源客户端 IP，优先读取 {@code X-Forwarded-For} 首个地址与 {@code X-Real-IP}。
     *
     * @param request 当前 HTTP 请求对象，可为 {@code null}
     * @return 解析到的客户端 IP；无法确定时返回 {@code unknown}
     */
    public String resolveClientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StrUtil.isNotBlank(forwarded)) {
            String first = StrUtil.subBefore(forwarded, ',', false).trim();
            if (StrUtil.isNotBlank(first)) {
                return first;
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (StrUtil.isNotBlank(realIp)) {
            return realIp.trim();
        }
        return StrUtil.blankToDefault(request.getRemoteAddr(), "unknown");
    }
}
