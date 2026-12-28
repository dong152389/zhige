package com.zhige.module.user.service;

import cn.hutool.crypto.digest.BCrypt;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.auth.vo.AuthTokenVO;
import com.zhige.module.user.dto.ChangePasswordRequest;
import com.zhige.module.user.dto.InitialCredentialsRequest;
import com.zhige.module.user.dto.UpdateProfileRequest;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import com.zhige.module.user.vo.UserProfileVO;
import com.zhige.security.JwtTokenService;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private SysUserMapper sysUserMapper;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private JwtTokenService jwtTokenService;

    @InjectMocks
    private UserService userService;

    @Test
    void changePasswordVerifiesOldPasswordAndRevokesAllRefreshTokens() {
        SysUser user = SysUser.builder()
                .id(10L)
                .passwordHash(BCrypt.hashpw("oldPass123"))
                .build();
        when(sysUserMapper.selectById(10L)).thenReturn(user);

        userService.changePassword(10L, new ChangePasswordRequest("oldPass123", "newPass456"));

        verify(sysUserMapper).updateById(any(SysUser.class));
        verify(refreshTokenService).revokeAllForUser(10L);
    }

    @Test
    void changePasswordRejectsWrongOldPassword() {
        SysUser user = SysUser.builder()
                .id(10L)
                .passwordHash(BCrypt.hashpw("oldPass123"))
                .build();
        when(sysUserMapper.selectById(10L)).thenReturn(user);

        assertThatThrownBy(() -> userService.changePassword(10L, new ChangePasswordRequest("wrong", "newPass456")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.USER_OLD_PASSWORD_INCORRECT);
        verify(sysUserMapper, never()).updateById(any(SysUser.class));
        verify(refreshTokenService, never()).revokeAllForUser(any());
    }

    @Test
    void updateProfileRejectsJavascriptAvatarUrl() {
        SysUser user = SysUser.builder().id(10L).nickname("old").avatarUrl("").bio("").build();
        when(sysUserMapper.selectById(10L)).thenReturn(user);

        assertThatThrownBy(() -> userService.updateProfile(10L, new UpdateProfileRequest("new", "bio", "javascript:alert(1)")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.USER_AVATAR_URL_INVALID);
    }

    @Test
    void updateProfileAcceptsValidRelativeOrHttpsAvatar() {
        SysUser user = SysUser.builder().id(10L).username("admin").nickname("old").avatarUrl("").bio("").role("ADMIN").status(1).build();
        when(sysUserMapper.selectById(10L)).thenReturn(user);

        UserProfileVO vo = userService.updateProfile(10L, new UpdateProfileRequest("站长", "Hello", "/uploads/2026/12/a.png"));

        assertThat(vo.getId()).isEqualTo("10");
        assertThat(vo.getNickname()).isEqualTo("站长");
        assertThat(vo.getAvatarUrl()).isEqualTo("/uploads/2026/12/a.png");
    }

    @Test
    void getCurrentUserProfileReturnsStringIdAndOmitsPassword() {
        SysUser user = SysUser.builder()
                .id(1882900001234567890L)
                .username("admin")
                .email("admin@zhige.local")
                .passwordHash("secret-hash")
                .nickname("站长")
                .avatarUrl("")
                .bio("Writer")
                .role("ADMIN")
                .status(1)
                .build();
        when(sysUserMapper.selectById(1882900001234567890L)).thenReturn(user);

        UserProfileVO vo = userService.getCurrentUserProfile(1882900001234567890L);

        assertThat(vo.getId()).isEqualTo("1882900001234567890");
        assertThat(vo.getUsername()).isEqualTo("admin");
        assertThat(vo.getRole()).isEqualTo("ADMIN");
    }

    @Test
    void completeInitialCredentialsUpdatesAccountAndIssuesFreshTokens() {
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
        when(sysUserMapper.selectById(1L)).thenReturn(user);
        when(sysUserMapper.selectCount(any())).thenReturn(0L, 0L);
        when(jwtTokenService.createAccessToken(1L, "dong_owner", "ADMIN", false)).thenReturn("fresh-jwt");
        when(refreshTokenService.issue(1L)).thenReturn("fresh-rt");
        when(jwtTokenService.getAccessTokenExpiresInSeconds()).thenReturn(1800L);

        AuthTokenVO vo = userService.completeInitialCredentials(
                1L,
                new InitialCredentialsRequest("admin", "dong_owner", "Owner@Example.com", "StrongPass123!"));

        ArgumentCaptor<SysUser> updateCaptor = ArgumentCaptor.forClass(SysUser.class);
        verify(sysUserMapper).updateById(updateCaptor.capture());
        SysUser updated = updateCaptor.getValue();
        assertThat(updated.getUsername()).isEqualTo("dong_owner");
        assertThat(updated.getEmail()).isEqualTo("owner@example.com");
        assertThat(updated.getMustChangeCredentials()).isFalse();
        assertThat(BCrypt.checkpw("StrongPass123!", updated.getPasswordHash())).isTrue();

        verify(refreshTokenService).revokeAllForUser(1L);
        assertThat(vo.getAccessToken()).isEqualTo("fresh-jwt");
        assertThat(vo.getRefreshToken()).isEqualTo("fresh-rt");
        assertThat(vo.getUser().getUsername()).isEqualTo("dong_owner");
        assertThat(vo.getUser().getEmail()).isEqualTo("owner@example.com");
        assertThat(vo.getUser().isMustChangeCredentials()).isFalse();
    }

    @Test
    void completeInitialCredentialsRejectsDefaultUsernameEmailOrSamePassword() {
        SysUser user = SysUser.builder()
                .id(1L)
                .username("admin")
                .email("admin@zhige.local")
                .passwordHash(BCrypt.hashpw("admin12345"))
                .role("ADMIN")
                .status(1)
                .mustChangeCredentials(true)
                .build();
        when(sysUserMapper.selectById(1L)).thenReturn(user);

        assertThatThrownBy(() -> userService.completeInitialCredentials(
                1L, new InitialCredentialsRequest("admin12345", "admin", "new@example.com", "NewStrongPass1")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.USER_USERNAME_MUST_CHANGE);

        assertThatThrownBy(() -> userService.completeInitialCredentials(
                1L, new InitialCredentialsRequest("admin12345", "newowner", "admin@zhige.local", "NewStrongPass1")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.USER_EMAIL_MUST_CHANGE);

        assertThatThrownBy(() -> userService.completeInitialCredentials(
                1L, new InitialCredentialsRequest("admin12345", "newowner", "new@example.com", "admin12345")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.USER_NEW_PASSWORD_SAME_AS_OLD);

        verify(sysUserMapper, never()).updateById(any(SysUser.class));
    }

    @Test
    void completeInitialCredentialsRejectsAlreadyInitializedAccount() {
        SysUser user = SysUser.builder()
                .id(1L)
                .username("owner")
                .email("owner@example.com")
                .passwordHash(BCrypt.hashpw("OldPass123"))
                .mustChangeCredentials(false)
                .build();
        when(sysUserMapper.selectById(1L)).thenReturn(user);

        assertThatThrownBy(() -> userService.completeInitialCredentials(
                1L, new InitialCredentialsRequest("OldPass123", "other", "other@example.com", "NewPass123!")))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.USER_INITIAL_SETUP_ALREADY_DONE);
    }
}
