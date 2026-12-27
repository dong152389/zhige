package com.zhige.security;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class BanService {

    static final String BAN_KEY_PREFIX = "auth:ban:";

    private final StringRedisTemplate redisTemplate;

    public void ban(Long userId) {
        if (userId == null) {
            return;
        }
        redisTemplate.opsForValue().set(banKey(userId), "1");
    }

    public void unban(Long userId) {
        if (userId == null) {
            return;
        }
        redisTemplate.delete(banKey(userId));
    }

    public boolean isBanned(Long userId) {
        if (userId == null) {
            return false;
        }
        return Boolean.TRUE.equals(redisTemplate.hasKey(banKey(userId)));
    }

    static String banKey(Long userId) {
        return BAN_KEY_PREFIX + userId;
    }
}
