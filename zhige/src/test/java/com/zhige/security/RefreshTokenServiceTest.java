package com.zhige.security;

import com.zhige.config.ZhigeProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;
    @Mock
    private SetOperations<String, String> setOperations;

    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        ZhigeProperties props = new ZhigeProperties();
        props.getJwt().setRefreshTokenExpireDays(7);
        service = new RefreshTokenService(redisTemplate, props);
    }

    @Test
    void issueStoresTokenAndTracksUserSet() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(redisTemplate.opsForSet()).thenReturn(setOperations);

        String token = service.issue(42L);

        assertThat(token).isNotBlank().hasSizeGreaterThanOrEqualTo(40);
        verify(valueOperations).set(eq("auth:rt:" + token), eq("42"), eq(Duration.ofDays(7)));
        verify(setOperations).add("auth:user_rts:42", token);
        verify(redisTemplate).expire("auth:user_rts:42", Duration.ofDays(7));
    }

    @Test
    void revokeAllForUserDeletesAllTokensAndIndexSet() {
        when(redisTemplate.opsForSet()).thenReturn(setOperations);
        when(setOperations.members("auth:user_rts:42")).thenReturn(Set.of("t1", "t2"));

        service.revokeAllForUser(42L);

        verify(redisTemplate).delete("auth:rt:t1");
        verify(redisTemplate).delete("auth:rt:t2");
        verify(redisTemplate).delete("auth:user_rts:42");
    }

    @Test
    void rotateDeletesOldAndIssuesNew() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(redisTemplate.opsForSet()).thenReturn(setOperations);

        String newToken = service.rotate("old-token", 42L);

        verify(redisTemplate).delete("auth:rt:old-token");
        verify(setOperations).remove("auth:user_rts:42", "old-token");
        assertThat(newToken).isNotBlank().isNotEqualTo("old-token");
    }
}
