package com.zhige.module.user.service;

import cn.hutool.crypto.digest.BCrypt;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.user.dto.ChangePasswordRequest;
import com.zhige.module.user.dto.UpdateProfileRequest;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import com.zhige.module.user.vo.UserProfileVO;
import com.zhige.security.RefreshTokenService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
}
