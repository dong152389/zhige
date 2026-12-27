package com.zhige.module.auth.service;

import cn.hutool.crypto.digest.BCrypt;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.admin.service.SysConfigService;
import com.zhige.module.auth.dto.LoginRequest;
import com.zhige.module.auth.dto.LogoutRequest;
import com.zhige.module.auth.dto.RefreshRequest;
import com.zhige.module.auth.dto.RegisterRequest;
import com.zhige.module.auth.dto.SendCodeRequest;
import com.zhige.module.auth.vo.AuthTokenVO;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import com.zhige.security.BanService;
import com.zhige.security.JwtTokenService;
import com.zhige.security.RateLimitService;
import com.zhige.security.RefreshTokenService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private SysConfigService sysConfigService;
    @Mock
    private EmailCodeService emailCodeService;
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
    void sendCodeRejectedWhenRegistrationDisabled() {
        when(sysConfigService.isRegistrationEnabled()).thenReturn(false);

        assertThatThrownBy(() -> authService.sendCode(new SendCodeRequest("a@example.com"), "1.2.3.4"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.REGISTRATION_DISABLED);
        verify(emailCodeService, never()).generateAndSend(any());
    }

    @Test
    void sendCodeRejectsAlreadyRegisteredEmail() {
        when(sysConfigService.isRegistrationEnabled()).thenReturn(true);
        when(sysUserMapper.selectCount(any())).thenReturn(1L);

        assertThatThrownBy(() -> authService.sendCode(new SendCodeRequest("used@example.com"), "1.2.3.4"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(emailCodeService, never()).generateAndSend(any());
    }

    @Test
    void registerRejectedWhenRegistrationDisabled() {
        when(sysConfigService.isRegistrationEnabled()).thenReturn(false);
        RegisterRequest req = new RegisterRequest("alice", "alice@example.com", "123456", "secret123", "Alice");

        assertThatThrownBy(() -> authService.register(req))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.REGISTRATION_DISABLED);
        verify(sysUserMapper, never()).insert(any(SysUser.class));
    }

    @Test
    void registerRejectedOnWrongEmailCode() {
        when(sysConfigService.isRegistrationEnabled()).thenReturn(true);
        when(sysUserMapper.selectCount(any())).thenReturn(0L, 0L);
        doThrow(new BizException(ErrorCode.BAD_REQUEST, "邮箱验证码错误或已过期"))
                .when(emailCodeService).verifyAndConsume("alice@example.com", "000000");
        RegisterRequest req = new RegisterRequest("alice", "Alice@Example.com", "000000", "secret123", "Alice");

        assertThatThrownBy(() -> authService.register(req))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(sysUserMapper, never()).insert(any(SysUser.class));
    }

    @Test
    void registerRejectedOnDuplicateUsername() {
        when(sysConfigService.isRegistrationEnabled()).thenReturn(true);
        when(sysUserMapper.selectCount(any())).thenReturn(1L);
        RegisterRequest req = new RegisterRequest("alice", "alice@example.com", "123456", "secret123", "Alice");

        assertThatThrownBy(() -> authService.register(req))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("用户名")
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(emailCodeService, never()).verifyAndConsume(any(), any());
    }

    @Test
    void registerRejectedOnDuplicateEmail() {
        when(sysConfigService.isRegistrationEnabled()).thenReturn(true);
        when(sysUserMapper.selectCount(any())).thenReturn(0L, 1L);
        RegisterRequest req = new RegisterRequest("alice", "alice@example.com", "123456", "secret123", "Alice");

        assertThatThrownBy(() -> authService.register(req))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("邮箱")
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        verify(emailCodeService, never()).verifyAndConsume(any(), any());
    }

    @Test
    void registerSuccessCreatesUserHashesPasswordAndIssuesTokens() {
        when(sysConfigService.isRegistrationEnabled()).thenReturn(true);
        when(sysUserMapper.selectCount(any())).thenReturn(0L, 0L);
        doAnswer(invocation -> {
            SysUser user = invocation.getArgument(0);
            user.setId(1882900001234567890L);
            return 1;
        }).when(sysUserMapper).insert(any(SysUser.class));
        when(jwtTokenService.createAccessToken(1882900001234567890L, "alice", "USER")).thenReturn("access-jwt");
        when(refreshTokenService.issue(1882900001234567890L)).thenReturn("refresh-opaque");
        when(jwtTokenService.getAccessTokenExpiresInSeconds()).thenReturn(1800L);

        AuthTokenVO vo = authService.register(new RegisterRequest("alice", "Alice@Example.com", "123456", "secret123", " "));

        ArgumentCaptor<SysUser> userCaptor = ArgumentCaptor.forClass(SysUser.class);
        verify(sysUserMapper).insert(userCaptor.capture());
        SysUser saved = userCaptor.getValue();
        assertThat(saved.getEmail()).isEqualTo("alice@example.com");
        assertThat(saved.getNickname()).isEqualTo("alice");
        assertThat(saved.getRole()).isEqualTo("USER");
        assertThat(saved.getStatus()).isEqualTo(1);
        assertThat(BCrypt.checkpw("secret123", saved.getPasswordHash())).isTrue();
        assertThat(vo.getAccessToken()).isEqualTo("access-jwt");
        assertThat(vo.getRefreshToken()).isEqualTo("refresh-opaque");
        assertThat(vo.getExpiresIn()).isEqualTo(1800L);
        assertThat(vo.getUser().getId()).isEqualTo("1882900001234567890");
    }

    @Test
    void loginSuccessReturnsTokens() {
        SysUser user = SysUser.builder()
                .id(101L)
                .username("alice")
                .email("alice@example.com")
                .passwordHash(BCrypt.hashpw("secret123"))
                .nickname("Alice")
                .role("USER")
                .status(1)
                .build();
        when(sysUserMapper.selectOne(any())).thenReturn(user);
        when(banService.isBanned(101L)).thenReturn(false);
        when(jwtTokenService.createAccessToken(101L, "alice", "USER")).thenReturn("access-jwt");
        when(refreshTokenService.issue(101L)).thenReturn("refresh-opaque");
        when(jwtTokenService.getAccessTokenExpiresInSeconds()).thenReturn(1800L);

        AuthTokenVO vo = authService.login(new LoginRequest("alice", "secret123"), "127.0.0.1");

        assertThat(vo.getAccessToken()).isEqualTo("access-jwt");
        assertThat(vo.getRefreshToken()).isEqualTo("refresh-opaque");
        assertThat(vo.getUser().getId()).isEqualTo("101");
        verify(rateLimitService).checkAndConsume("auth:login:ip:127.0.0.1", 20, 60);
        verify(rateLimitService).checkAndConsume("auth:login:account:alice", 10, 60);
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
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void loginRejectsWrongPasswordWith40001() {
        SysUser user = SysUser.builder()
                .id(103L)
                .username("alice")
                .passwordHash(BCrypt.hashpw("correct-pass"))
                .status(1)
                .build();
        when(sysUserMapper.selectOne(any())).thenReturn(user);

        assertThatThrownBy(() -> authService.login(new LoginRequest("alice", "wrong-pass"), "127.0.0.1"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void refreshRotatesTokenAndReturnsNewPair() {
        SysUser user = SysUser.builder()
                .id(201L)
                .username("alice")
                .email("alice@example.com")
                .nickname("Alice")
                .role("USER")
                .status(1)
                .build();
        when(refreshTokenService.getUserId("old-rt")).thenReturn(201L);
        when(sysUserMapper.selectById(201L)).thenReturn(user);
        when(banService.isBanned(201L)).thenReturn(false);
        when(refreshTokenService.rotate("old-rt", 201L)).thenReturn("new-rt");
        when(jwtTokenService.createAccessToken(201L, "alice", "USER")).thenReturn("new-access");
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
                .isEqualTo(ErrorCode.REFRESH_TOKEN_INVALID);
    }

    @Test
    void refreshRevokesAllTokensAndRejectsBannedUser() {
        SysUser banned = SysUser.builder().id(202L).username("evil").role("USER").status(0).build();
        when(refreshTokenService.getUserId("rt-banned")).thenReturn(202L);
        when(sysUserMapper.selectById(202L)).thenReturn(banned);

        assertThatThrownBy(() -> authService.refresh(new RefreshRequest("rt-banned")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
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
