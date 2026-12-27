package com.zhige.security;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * 基于 Redis 的用户封禁状态管理服务。
 */
@Service
@RequiredArgsConstructor
public class BanService {

    static final String BAN_KEY_PREFIX = "auth:ban:";

    private final StringRedisTemplate redisTemplate;

    /**
     * 将指定用户加入 Redis 封禁名单。
     *
     * @param userId 目标用户 ID；为 {@code null} 时忽略
     */
    public void ban(Long userId) {
        if (userId == null) {
            return;
        }
        redisTemplate.opsForValue().set(banKey(userId), "1");
    }

    /**
     * 将指定用户移出 Redis 封禁名单。
     *
     * @param userId 目标用户 ID；为 {@code null} 时忽略
     */
    public void unban(Long userId) {
        if (userId == null) {
            return;
        }
        redisTemplate.delete(banKey(userId));
    }

    /**
     * 判断指定用户当前是否处于封禁状态。
     *
     * @param userId 目标用户 ID；为 {@code null} 时返回 {@code false}
     * @return 若存在封禁键则返回 {@code true}，否则返回 {@code false}
     */
    public boolean isBanned(Long userId) {
        if (userId == null) {
            return false;
        }
        return Boolean.TRUE.equals(redisTemplate.hasKey(banKey(userId)));
    }

    /**
     * 拼接用户在 Redis 中的封禁键名。
     *
     * @param userId 目标用户 ID
     * @return 完整 Redis 键名
     */
    static String banKey(Long userId) {
        return BAN_KEY_PREFIX + userId;
    }
}
