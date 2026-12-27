package com.zhige.module.user.service;

import cn.hutool.crypto.digest.BCrypt;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;
import com.zhige.module.kb.constant.KbConstants;
import com.zhige.module.kb.entity.KbBook;
import com.zhige.module.kb.mapper.KbBookMapper;
import com.zhige.module.user.dto.ChangePasswordRequest;
import com.zhige.module.user.dto.UpdateProfileRequest;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import com.zhige.module.user.vo.PublicUserProfileVO;
import com.zhige.module.user.vo.UserProfileVO;
import com.zhige.security.RefreshTokenService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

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
    private KbBookMapper kbBookMapper;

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
                .isEqualTo(ErrorCode.BAD_REQUEST);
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
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void updateProfileAcceptsValidRelativeOrHttpsAvatar() {
        SysUser user = SysUser.builder().id(10L).username("alice").nickname("old").avatarUrl("").bio("").role("USER").status(1).build();
        when(sysUserMapper.selectById(10L)).thenReturn(user);

        UserProfileVO vo = userService.updateProfile(10L, new UpdateProfileRequest("Alice", "Hello", "/uploads/2026/12/a.png"));

        assertThat(vo.getId()).isEqualTo("10");
        assertThat(vo.getNickname()).isEqualTo("Alice");
        assertThat(vo.getAvatarUrl()).isEqualTo("/uploads/2026/12/a.png");
    }

    @Test
    void getPublicProfileReturnsNotFoundWhenMissingOrBanned() {
        when(sysUserMapper.selectOne(any())).thenReturn(null);
        assertThatThrownBy(() -> userService.getPublicProfile("ghost"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);

        SysUser banned = SysUser.builder().id(20L).username("bad").status(0).build();
        when(sysUserMapper.selectOne(any())).thenReturn(banned);
        assertThatThrownBy(() -> userService.getPublicProfile("bad"))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    @Test
    void getPublicProfileReturnsPublicFieldsOnly() {
        SysUser active = SysUser.builder()
                .id(1882900001234567892L)
                .username("alice")
                .email("secret@example.com")
                .nickname("Alice")
                .bio("Writer")
                .avatarUrl("/uploads/a.png")
                .status(1)
                .build();
        when(sysUserMapper.selectOne(any())).thenReturn(active);
        when(kbBookMapper.selectList(any())).thenReturn(List.of(
                KbBook.builder()
                        .id(5001L)
                        .ownerId(active.getId())
                        .slug("spring-guide")
                        .name("Spring Guide")
                        .description("Notes")
                        .coverUrl("/uploads/cover.png")
                        .category("TECH")
                        .visibility(KbConstants.VISIBILITY_PUBLIC)
                        .auditStatus(KbConstants.AUDIT_STATUS_NORMAL)
                        .likeCount(12)
                        .starCount(5)
                        .deletedTs(0L)
                        .build()
        ));

        PublicUserProfileVO vo = userService.getPublicProfile("alice");

        assertThat(vo.getId()).isEqualTo("1882900001234567892");
        assertThat(vo.getUsername()).isEqualTo("alice");
        assertThat(vo.getPublicBookCount()).isEqualTo(1L);
        assertThat(vo.getBooks()).hasSize(1);
        assertThat(vo.getBooks().getFirst().getId()).isEqualTo("5001");
        assertThat(vo.getBooks().getFirst().getSlug()).isEqualTo("spring-guide");
        assertThat(vo.getBooks().getFirst().getLikeCount()).isEqualTo(12);
        assertThat(vo.getBooks().getFirst().getStarCount()).isEqualTo(5);
    }
}
