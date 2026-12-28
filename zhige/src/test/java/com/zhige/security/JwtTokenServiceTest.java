package com.zhige.security;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.config.ZhigeProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenServiceTest {

    private ZhigeProperties properties;
    private JwtTokenService jwtTokenService;

    @BeforeEach
    void setUp() {
        properties = new ZhigeProperties();
        properties.getJwt().setSecret("test-secret-key-at-least-32-characters-long-12345");
        properties.getJwt().setAccessTokenExpireMinutes(30);
        properties.getJwt().setBookAccessTokenExpireHours(24);
        jwtTokenService = new JwtTokenService(properties);
    }

    @Test
    void accessTokenRoundTripPreservesPrincipal() {
        Long userId = 1882900001234567890L;
        String token = jwtTokenService.createAccessToken(userId, "alice", "ADMIN");

        UserPrincipal principal = jwtTokenService.parseAccessToken(token);

        assertThat(principal.userId()).isEqualTo(userId);
        assertThat(principal.username()).isEqualTo("alice");
        assertThat(principal.role()).isEqualTo("ADMIN");
        assertThat(principal.isAdmin()).isTrue();
        assertThat(principal.mustChangeCredentials()).isFalse();
    }

    @Test
    void accessTokenRoundTripPreservesMustChangeCredentialsFlag() {
        String token = jwtTokenService.createAccessToken(1L, "admin", "ADMIN", true);

        UserPrincipal principal = jwtTokenService.parseAccessToken(token);

        assertThat(principal.userId()).isEqualTo(1L);
        assertThat(principal.username()).isEqualTo("admin");
        assertThat(principal.isAdmin()).isTrue();
        assertThat(principal.mustChangeCredentials()).isTrue();
    }

    @Test
    void tamperedAccessTokenIsRejectedWithUnauthorized() {
        String token = jwtTokenService.createAccessToken(1001L, "bob", "USER");
        String[] parts = token.split("\\.");
        char lastChar = parts[2].charAt(parts[2].length() - 1);
        char flipped = lastChar == 'a' ? 'b' : 'a';
        String tampered = parts[0] + "." + parts[1] + "." + parts[2].substring(0, parts[2].length() - 1) + flipped;

        assertThatThrownBy(() -> jwtTokenService.parseAccessToken(tampered))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.UNAUTHORIZED);
    }

    @Test
    void tokenSignedWithDifferentSecretIsRejected() {
        ZhigeProperties otherProps = new ZhigeProperties();
        otherProps.getJwt().setSecret("another-secret-key-that-is-also-very-long-987654");
        JwtTokenService otherService = new JwtTokenService(otherProps);

        String foreignToken = otherService.createAccessToken(1001L, "bob", "USER");

        assertThatThrownBy(() -> jwtTokenService.parseAccessToken(foreignToken))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.UNAUTHORIZED);
    }

    @Test
    void expiredAccessTokenIsRejected() {
        Instant issuedAt = Instant.now().minus(60, ChronoUnit.MINUTES);
        Instant expiredAt = Instant.now().minus(1, ChronoUnit.MINUTES);
        String expiredToken = jwtTokenService.createAccessToken(1001L, "bob", "USER", issuedAt, expiredAt);

        assertThatThrownBy(() -> jwtTokenService.parseAccessToken(expiredToken))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.UNAUTHORIZED);
    }

    @Test
    void bookAccessTokenRoundTripValidatesBookIdAndPasswordVersion() {
        Long bookId = 998877665544332211L;
        String token = jwtTokenService.createBookAccessToken(bookId, 3);

        JwtTokenService.BookAccessClaims claims = jwtTokenService.parseBookAccessToken(token);

        assertThat(claims.bookId()).isEqualTo(bookId);
        assertThat(claims.passwordVersion()).isEqualTo(3);
    }

    @Test
    void expiredBookAccessTokenThrowsBookPasswordRequired() {
        Instant issuedAt = Instant.now().minus(2, ChronoUnit.HOURS);
        Instant expiredAt = Instant.now().minus(1, ChronoUnit.MINUTES);
        String expiredToken = jwtTokenService.createBookAccessToken(42L, 1, issuedAt, expiredAt);

        assertThatThrownBy(() -> jwtTokenService.parseBookAccessToken(expiredToken))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.BOOK_PASSWORD_REQUIRED);
    }

    @Test
    void accessTokenCannotBeUsedAsBookAccessTokenAndViceVersa() {
        String userToken = jwtTokenService.createAccessToken(1001L, "bob", "USER");
        String bookToken = jwtTokenService.createBookAccessToken(2002L, 2);

        assertThatThrownBy(() -> jwtTokenService.parseBookAccessToken(userToken))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.BOOK_PASSWORD_REQUIRED);

        assertThatThrownBy(() -> jwtTokenService.parseAccessToken(bookToken))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.UNAUTHORIZED);
    }
}
