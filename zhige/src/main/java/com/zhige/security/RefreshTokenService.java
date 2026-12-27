package com.zhige.security;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.zhige.config.ZhigeProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    static final String TOKEN_KEY_PREFIX = "auth:rt:";
    static final String USER_TOKENS_KEY_PREFIX = "auth:user_rts:";

    private final SecureRandom secureRandom = new SecureRandom();
    private final StringRedisTemplate redisTemplate;
    private final ZhigeProperties zhigeProperties;

    public String issue(Long userId) {
        String token = generateOpaqueToken();
        Duration ttl = Duration.ofDays(zhigeProperties.getJwt().getRefreshTokenExpireDays());
        String userTokensKey = userTokensKey(userId);

        redisTemplate.opsForValue().set(tokenKey(token), String.valueOf(userId), ttl);
        redisTemplate.opsForSet().add(userTokensKey, token);
        redisTemplate.expire(userTokensKey, ttl);
        return token;
    }

    public Long getUserId(String token) {
        if (StrUtil.isBlank(token)) {
            return null;
        }
        String raw = redisTemplate.opsForValue().get(tokenKey(token.trim()));
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public String rotate(String oldToken, Long userId) {
        revoke(oldToken, userId);
        return issue(userId);
    }

    public void revoke(String token) {
        if (StrUtil.isBlank(token)) {
            return;
        }
        String normalized = token.trim();
        Long userId = getUserId(normalized);
        revoke(normalized, userId);
    }

    private void revoke(String token, Long userId) {
        redisTemplate.delete(tokenKey(token));
        if (userId != null) {
            redisTemplate.opsForSet().remove(userTokensKey(userId), token);
        }
    }

    public void revokeAllForUser(Long userId) {
        if (userId == null) {
            return;
        }
        String userTokensKey = userTokensKey(userId);
        Set<String> tokens = redisTemplate.opsForSet().members(userTokensKey);
        if (CollUtil.isNotEmpty(tokens)) {
            for (String token : tokens) {
                if (StrUtil.isNotBlank(token)) {
                    redisTemplate.delete(tokenKey(token));
                }
            }
        }
        redisTemplate.delete(userTokensKey);
    }

    private String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String tokenKey(String token) {
        return TOKEN_KEY_PREFIX + token;
    }

    static String userTokensKey(Long userId) {
        return USER_TOKENS_KEY_PREFIX + userId;
    }
}
