package com.zhige.module.auth.service;

import cn.hutool.crypto.digest.BCrypt;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.auth.dto.LoginRequest;
import com.zhige.module.auth.dto.LogoutRequest;
import com.zhige.module.auth.dto.RefreshRequest;
import com.zhige.module.auth.vo.AuthTokenVO;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import com.zhige.security.BanService;
import com.zhige.security.JwtTokenService;
import com.zhige.security.RateLimitService;
import com.zhige.security.RefreshTokenService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private JwtTokenService jwtTokenService;
    @Mock
    private RefreshTokenService refreshTokenService;
    @Mock
    private BanService banService;
    @Mock
    private RateLimitService rateLimitService;

    @InjectMocks
    private AuthService authService;

    @Test
    void loginSuccessReturnsTokens() {
        SysUser user = SysUser.builder()
                .id(101L)
                .username("admin")
                .email("admin@zhige.local")
                .passwordHash(BCrypt.hashpw("secret123"))
                .nickname("站长")
                .role("ADMIN")
                .status(1)
                .build();
        when(sysUserMapper.selectOne(any())).thenReturn(user);
        when(banService.isBanned(101L)).thenReturn(false);
        when(jwtTokenService.createAccessToken(101L, "admin", "ADMIN", false)).thenReturn("access-jwt");
        when(refreshTokenService.issue(101L)).thenReturn("refresh-opaque");
        when(jwtTokenService.getAccessTokenExpiresInSeconds()).thenReturn(1800L);

        AuthTokenVO vo = authService.login(new LoginRequest("admin", "secret123"), "127.0.0.1");

        assertThat(vo.getAccessToken()).isEqualTo("access-jwt");
        assertThat(vo.getRefreshToken()).isEqualTo("refresh-opaque");
        assertThat(vo.getUser().getId()).isEqualTo("101");
        assertThat(vo.getUser().isMustChangeCredentials()).isFalse();
        verify(rateLimitService).checkAndConsume("auth:login:ip:127.0.0.1", 20, 60);
        verify(rateLimitService).checkAndConsume("auth:login:account:admin", 10, 60);
    }

    @Test
    void loginPropagatesMustChangeCredentialsFlagToTokenAndProfile() {
        SysUser user = SysUser.builder()
                .id(1L)
                .username("admin")
                .email("admin@zhige.local")
                .passwordHash(BCrypt.hashpw("admin"))
                .nickname("管理员")
                .role("ADMIN")
                .status(1)
                .mustChangeCredentials(true)
                .build();
        when(sysUserMapper.selectOne(any())).thenReturn(user);
        when(banService.isBanned(1L)).thenReturn(false);
        when(jwtTokenService.createAccessToken(1L, "admin", "ADMIN", true)).thenReturn("pending-jwt");
        when(refreshTokenService.issue(1L)).thenReturn("refresh-opaque");
        when(jwtTokenService.getAccessTokenExpiresInSeconds()).thenReturn(1800L);

        AuthTokenVO vo = authService.login(new LoginRequest("admin", "admin"), "127.0.0.1");

        assertThat(vo.getAccessToken()).isEqualTo("pending-jwt");
        assertThat(vo.getUser().isMustChangeCredentials()).isTrue();
    }

    @Test
    void loginRejectsBannedUserWith40301() {
        SysUser banned = SysUser.builder()
                .id(102L)
                .username("mallory")
                .email("mallory@example.com")
                .passwordHash(BCrypt.hashpw("secret123"))
                .role("USER")
                .status(0)
                .build();
        when(sysUserMapper.selectOne(any())).thenReturn(banned);

        assertThatThrownBy(() -> authService.login(new LoginRequest("mallory", "secret123"), "127.0.0.1"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("封禁")
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.ACCOUNT_BANNED);
    }

    @Test
    void loginRejectsWrongPasswordWith40007() {
        SysUser user = SysUser.builder()
                .id(103L)
                .username("admin")
                .passwordHash(BCrypt.hashpw("correct-pass"))
                .status(1)
                .build();
        when(sysUserMapper.selectOne(any())).thenReturn(user);

        assertThatThrownBy(() -> authService.login(new LoginRequest("admin", "wrong-pass"), "127.0.0.1"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.LOGIN_CREDENTIALS_INVALID);
    }

    @Test
    void refreshRotatesTokenAndReturnsNewPair() {
        SysUser user = SysUser.builder()
                .id(201L)
                .username("admin")
                .email("admin@zhige.local")
                .nickname("站长")
                .role("ADMIN")
                .status(1)
                .build();
        when(refreshTokenService.getUserId("old-rt")).thenReturn(201L);
        when(sysUserMapper.selectById(201L)).thenReturn(user);
        when(banService.isBanned(201L)).thenReturn(false);
        when(refreshTokenService.rotate("old-rt", 201L)).thenReturn("new-rt");
        when(jwtTokenService.createAccessToken(201L, "admin", "ADMIN", false)).thenReturn("new-access");
        when(jwtTokenService.getAccessTokenExpiresInSeconds()).thenReturn(1800L);

        AuthTokenVO vo = authService.refresh(new RefreshRequest("old-rt"));

        assertThat(vo.getAccessToken()).isEqualTo("new-access");
        assertThat(vo.getRefreshToken()).isEqualTo("new-rt");
        verify(refreshTokenService).rotate("old-rt", 201L);
    }

    @Test
    void refreshRejectsInvalidTokenWith40102() {
        when(refreshTokenService.getUserId("bad-rt")).thenReturn(null);

        assertThatThrownBy(() -> authService.refresh(new RefreshRequest("bad-rt")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.REFRESH_TOKEN_INVALID);
    }

    @Test
    void refreshRevokesAllTokensAndRejectsBannedUser() {
        SysUser banned = SysUser.builder().id(202L).username("evil").role("USER").status(0).build();
        when(refreshTokenService.getUserId("rt-banned")).thenReturn(202L);
        when(sysUserMapper.selectById(202L)).thenReturn(banned);

        assertThatThrownBy(() -> authService.refresh(new RefreshRequest("rt-banned")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.ACCOUNT_BANNED);
        verify(refreshTokenService).revokeAllForUser(202L);
    }

    @Test
    void logoutRevokesProvidedRefreshTokenAndIgnoresEmpty() {
        authService.logout(new LogoutRequest("my-rt"));
        verify(refreshTokenService).revoke(eq("my-rt"));

        authService.logout(null);
        authService.logout(new LogoutRequest("  "));
        verify(refreshTokenService, never()).revoke("  ");
    }
}
