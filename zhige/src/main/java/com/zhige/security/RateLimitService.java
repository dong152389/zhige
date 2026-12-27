package com.zhige.security;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class RateLimitService {

    private static final String KEY_PREFIX = "rl:";
    private static final DefaultRedisScript<Long> INCR_WITH_EXPIRE_SCRIPT = createIncrScript();

    private final StringRedisTemplate redisTemplate;

    public void checkAndConsume(String bucketKey, int maxRequests, int windowSeconds) {
        if (StrUtil.isBlank(bucketKey) || maxRequests <= 0 || windowSeconds <= 0) {
            return;
        }
        String fullKey = KEY_PREFIX + bucketKey;
        Long count = redisTemplate.execute(INCR_WITH_EXPIRE_SCRIPT, List.of(fullKey), String.valueOf(windowSeconds));
        if (count != null && count > maxRequests) {
            throw new BizException(ErrorCode.TOO_MANY_REQUESTS);
        }
    }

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

    private static DefaultRedisScript<Long> createIncrScript() {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setResultType(Long.class);
        script.setScriptText("""
                local current = redis.call('INCR', KEYS[1])
                if current == 1 then
                    redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]))
                end
                return current
                """);
        return script;
    }
}
