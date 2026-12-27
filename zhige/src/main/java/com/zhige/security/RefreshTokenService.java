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

/**
 * 基于 Redis 的不透明刷新令牌（RefreshToken）管理服务。
 * <p>
 * 支持令牌签发、查询关联用户、单次轮换以及按令牌或按用户批量吊销。
 */
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    static final String TOKEN_KEY_PREFIX = "auth:rt:";
    static final String USER_TOKENS_KEY_PREFIX = "auth:user_rts:";

    private final SecureRandom secureRandom = new SecureRandom();
    private final StringRedisTemplate redisTemplate;
    private final ZhigeProperties zhigeProperties;

    /**
     * 为指定用户生成新的不透明刷新令牌并写入 Redis 索引集合。
     *
     * @param userId 目标用户 ID
     * @return 新签发的刷新令牌字符串
     */
    public String issue(Long userId) {
        String token = generateOpaqueToken();
        Duration ttl = Duration.ofDays(zhigeProperties.getJwt().getRefreshTokenExpireDays());
        String userTokensKey = userTokensKey(userId);

        redisTemplate.opsForValue().set(tokenKey(token), String.valueOf(userId), ttl);
        redisTemplate.opsForSet().add(userTokensKey, token);
        redisTemplate.expire(userTokensKey, ttl);
        return token;
    }

    /**
     * 根据刷新令牌查询其绑定的用户 ID。
     *
     * @param token 刷新令牌字符串
     * @return 绑定的用户 ID；若令牌为空、不存在或存储值非法则返回 {@code null}
     */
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

    /**
     * 轮换刷新令牌：吊销旧令牌并为同一用户签发新令牌。
     *
     * @param oldToken 待吊销的旧刷新令牌
     * @param userId   目标用户 ID
     * @return 新签发的刷新令牌字符串
     */
    public String rotate(String oldToken, Long userId) {
        revoke(oldToken, userId);
        return issue(userId);
    }

    /**
     * 根据令牌值吊销单个刷新令牌，并同步从所属用户集合中移除。
     *
     * @param token 待吊销的刷新令牌；为空时直接忽略
     */
    public void revoke(String token) {
        if (StrUtil.isBlank(token)) {
            return;
        }
        String normalized = token.trim();
        Long userId = getUserId(normalized);
        revoke(normalized, userId);
    }

    /**
     * 删除指定刷新令牌键，并在已知用户 ID 时将其从用户令牌集合中移除。
     *
     * @param token  规范化后的刷新令牌
     * @param userId 关联的用户 ID（可为 {@code null}）
     */
    private void revoke(String token, Long userId) {
        redisTemplate.delete(tokenKey(token));
        if (userId != null) {
            redisTemplate.opsForSet().remove(userTokensKey(userId), token);
        }
    }

    /**
     * 吊销指定用户名下的全部刷新令牌（如修改密码或账号封禁场景）。
     *
     * @param userId 目标用户 ID；为 {@code null} 时直接忽略
     */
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

    /**
     * 使用密码学安全随机数生成 256 位 URL 安全 Base64 不透明令牌。
     *
     * @return 随机生成的刷新令牌字符串
     */
    private String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * 拼接单个刷新令牌对应的 Redis 键名。
     *
     * @param token 刷新令牌字符串
     * @return 完整 Redis 键名
     */
    static String tokenKey(String token) {
        return TOKEN_KEY_PREFIX + token;
    }

    /**
     * 拼接用户刷新令牌集合对应的 Redis 键名。
     *
     * @param userId 目标用户 ID
     * @return 完整 Redis 键名
     */
    static String userTokensKey(Long userId) {
        return USER_TOKENS_KEY_PREFIX + userId;
    }
}
